package com.settlegrid.orchestrator.saga;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.SagaState;
import com.settlegrid.contracts.dto.ClearingDtos.ClearingSubmissionResponse;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import com.settlegrid.contracts.dto.LedgerDtos.CompensateReservationRequest;
import com.settlegrid.contracts.dto.LedgerDtos.FinalizeSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.SettlementJournalResponse;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.orchestrator.domain.OutboxEventEntity;
import com.settlegrid.orchestrator.domain.OutboxStatus;
import com.settlegrid.orchestrator.domain.PaymentSagaEntity;
import com.settlegrid.orchestrator.repository.OutboxEventRepository;
import com.settlegrid.orchestrator.repository.PaymentSagaRepository;
import com.settlegrid.orchestrator.saga.SagaOrchestrationService.OutboxPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Lease-based PostgreSQL SKIP LOCKED outbox poller driving Saga clearing finality
 * and deterministic compensating reversals under injected rail faults or crashes.
 */
@Component
public class OutboxRelayScheduler {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);
    private static final int MAX_ATTEMPTS = 4;

    private final OutboxEventRepository outboxRepository;
    private final PaymentSagaRepository sagaRepository;
    private final DownstreamClients downstreamClients;
    private final ObjectMapper objectMapper;

    public OutboxRelayScheduler(
            OutboxEventRepository outboxRepository,
            PaymentSagaRepository sagaRepository,
            DownstreamClients downstreamClients,
            ObjectMapper objectMapper
    ) {
        this.outboxRepository = outboxRepository;
        this.sagaRepository = sagaRepository;
        this.downstreamClients = downstreamClients;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 400)
    @Transactional
    public void pollAndDispatch() {
        List<OutboxEventEntity> batch = outboxRepository.claimReadyBatch(Instant.now());
        for (OutboxEventEntity event : batch) {
            processEvent(event);
        }
    }

    @Transactional
    public void replayDeadLetter(UUID outboxId) {
        OutboxEventEntity event = outboxRepository.findById(outboxId)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Outbox event not found"));
        if (event.getStatus() != OutboxStatus.DEAD_LETTER) {
            throw new DomainException(ErrorCode.INVALID_REQUEST, "Only DEAD_LETTER events can be replayed");
        }
        event.setStatus(OutboxStatus.PENDING);
        event.setAttemptCount(0);
        event.setNextAttemptAt(Instant.now());
        event.setLastError(null);
        outboxRepository.save(event);
    }

    public void processEvent(OutboxEventEntity event) {
        Instant now = Instant.now();
        event.setStatus(OutboxStatus.PROCESSING);
        event.setLockedUntil(now.plusSeconds(30));
        outboxRepository.save(event);

        try {
            OutboxPayload payload = objectMapper.readValue(event.getPayloadJson(), OutboxPayload.class);
            PaymentSagaEntity saga = sagaRepository.findById(payload.sagaId())
                    .orElseThrow(() -> new IllegalStateException("Missing saga " + payload.sagaId()));

            if ("SUBMIT_CLEARING".equals(event.getEventType())) {
                handleClearingSubmission(saga, payload.actorMasked());
            } else if ("COMPENSATE_SAGA".equals(event.getEventType())) {
                handleCompensation(saga, payload.actorMasked());
            }

            event.setStatus(OutboxStatus.COMPLETED);
            event.setLockedUntil(null);
            outboxRepository.save(event);
        } catch (Exception ex) {
            int nextAttempt = event.getAttemptCount() + 1;
            event.setAttemptCount(nextAttempt);
            event.setLockedUntil(null);
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            event.setLastError(msg.length() > 250 ? msg.substring(0, 250) : msg);

            if (nextAttempt >= MAX_ATTEMPTS) {
                event.setStatus(OutboxStatus.DEAD_LETTER);
                log.error("Outbox event {} moved to DEAD_LETTER after {} attempts: {}",
                        event.getId(), nextAttempt, msg);
            } else {
                event.setStatus(OutboxStatus.PENDING);
                long backoffSec = (long) Math.pow(2, nextAttempt);
                event.setNextAttemptAt(Instant.now().plus(Duration.ofSeconds(backoffSec)));
            }
            outboxRepository.save(event);
        }
    }

    private void handleClearingSubmission(PaymentSagaEntity saga, String actorMasked) {
        if (saga.getState().isTerminal()) {
            return;
        }
        ClearingSubmissionResponse clearing = downstreamClients.submitClearing(new SubmitClearingRequest(
                saga.getId(),
                saga.getCorrelationId(),
                saga.getRailType(),
                saga.getSourceAccountId(),
                saga.getTargetAccountId(),
                saga.getSourceAccountNumber(),
                saga.getTargetAccountNumber(),
                saga.getSourceInstitution(),
                saga.getTargetInstitution(),
                saga.getClearingShardIndex() != null ? saga.getClearingShardIndex() : 0,
                saga.getAmount(),
                saga.getFeeAmount(),
                saga.getCurrency()
        ));

        saga.setClearingInstructionId(clearing.clearingInstructionId());
        if (saga.getState() == SagaState.FUNDS_RESERVED) {
            saga.advanceTo(SagaState.CLEARING_SUBMITTED);
        }

        if (clearing.status() == ClearingStatus.ACCEPTED) {
            SettlementJournalResponse finalized = downstreamClients.finalizeSettlement(new FinalizeSettlementRequest(
                    saga.getId(),
                    "FIN-" + saga.getId(),
                    saga.getCorrelationId(),
                    saga.getSourceAccountId(),
                    saga.getTargetAccountId(),
                    saga.getClearingShardIndex() != null ? saga.getClearingShardIndex() : 0,
                    saga.getAmount().subtract(saga.getFeeAmount()),
                    saga.getFeeAmount(),
                    saga.getCurrency(),
                    actorMasked
            ));
            saga.setSettlementJournalId(finalized.journalId());
            saga.advanceTo(SagaState.SETTLED);
            sagaRepository.save(saga);
        } else if (clearing.status() == ClearingStatus.QUEUED_FOR_NETTING) {
            saga.advanceTo(SagaState.BATCH_QUEUED);
            sagaRepository.save(saga);
        } else {
            saga.setFailureCode(clearing.pacs002Code() != null ? clearing.pacs002Code() : clearing.status().name());
            saga.setFailureReason(clearing.failureReason());
            saga.advanceTo(SagaState.COMPENSATING);
            sagaRepository.save(saga);
            handleCompensation(saga, actorMasked);
        }
    }

    private void handleCompensation(PaymentSagaEntity saga, String actorMasked) {
        if (saga.getState() == SagaState.COMPENSATED) {
            return;
        }
        SettlementJournalResponse rev = downstreamClients.compensateReservation(new CompensateReservationRequest(
                saga.getId(),
                "CMP-" + saga.getId(),
                saga.getCorrelationId(),
                saga.getSourceAccountId(),
                saga.getClearingShardIndex() != null ? saga.getClearingShardIndex() : 0,
                saga.getAmount(),
                saga.getCurrency(),
                saga.getFailureReason() != null ? saga.getFailureReason() : "Clearing failure compensation",
                actorMasked
        ));
        saga.setCompensationJournalId(rev.journalId());
        saga.advanceTo(SagaState.COMPENSATED);
        sagaRepository.save(saga);
    }
}
