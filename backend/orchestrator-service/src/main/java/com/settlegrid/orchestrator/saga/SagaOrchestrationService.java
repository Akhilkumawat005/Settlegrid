package com.settlegrid.orchestrator.saga;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.settlegrid.contracts.crypto.DigestUtil;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.domain.SagaState;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsResponse;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import com.settlegrid.contracts.security.PiiMaskingUtil;
import com.settlegrid.orchestrator.domain.IdempotencyRecordEntity;
import com.settlegrid.orchestrator.domain.OutboxEventEntity;
import com.settlegrid.orchestrator.domain.PaymentSagaEntity;
import com.settlegrid.orchestrator.guard.CurrencyAndVelocityGuards.PaymentGuardChain;
import com.settlegrid.orchestrator.guard.PaymentGuardContext;
import com.settlegrid.orchestrator.repository.IdempotencyRecordRepository;
import com.settlegrid.orchestrator.repository.OutboxEventRepository;
import com.settlegrid.orchestrator.repository.PaymentSagaRepository;
import com.settlegrid.orchestrator.saga.SagaDtos.InitiatePaymentRequest;
import com.settlegrid.orchestrator.saga.SagaDtos.NettedBatchCallbackPayload;
import com.settlegrid.orchestrator.saga.SagaDtos.OutboxEventView;
import com.settlegrid.orchestrator.saga.SagaDtos.SagaView;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Orchestrates idempotent Saga initiation, guard validation, ledger reservation,
 * transactional outbox enqueueing, and batch-netting settlement callbacks.
 */
@Service
public class SagaOrchestrationService {
    private final PaymentSagaRepository sagaRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final OutboxEventRepository outboxRepository;
    private final IdempotencyLockProvider lockProvider;
    private final PaymentGuardChain guardChain;
    private final DownstreamClients downstreamClients;
    private final ObjectMapper objectMapper;

    public SagaOrchestrationService(
            PaymentSagaRepository sagaRepository,
            IdempotencyRecordRepository idempotencyRepository,
            OutboxEventRepository outboxRepository,
            IdempotencyLockProvider lockProvider,
            PaymentGuardChain guardChain,
            DownstreamClients downstreamClients,
            ObjectMapper objectMapper
    ) {
        this.sagaRepository = sagaRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.outboxRepository = outboxRepository;
        this.lockProvider = lockProvider;
        this.guardChain = guardChain;
        this.downstreamClients = downstreamClients;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public SagaView initiatePayment(
            AuthenticatedPrincipal principal,
            String idempotencyKey,
            InitiatePaymentRequest req
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 120) {
            throw new DomainException(ErrorCode.INVALID_REQUEST,
                    "Header Idempotency-Key (1..120 chars) is required");
        }

        lockProvider.acquireIdempotencyLock(idempotencyKey);
        String requestHash = computeRequestHash(req);

        Optional<IdempotencyRecordEntity> existing = idempotencyRepository.findById(idempotencyKey);
        if (existing.isPresent()) {
            IdempotencyRecordEntity rec = existing.get();
            if (!rec.getActorId().equals(principal.userId()) || !rec.getRequestHash().equals(requestHash)) {
                throw new DomainException(
                        ErrorCode.IDEMPOTENCY_PAYLOAD_MISMATCH,
                        "Idempotency-Key already used with a different payload or actor"
                );
            }
            SagaView cached = deserializeView(rec.getResponseBody());
            PaymentSagaEntity latest = sagaRepository.findById(cached.id()).orElse(null);
            return latest != null ? SagaView.from(latest, true) : cached;
        }

        AccountSnapshot source = downstreamClients.fetchAccount(req.sourceAccountId());
        AccountSnapshot target = downstreamClients.fetchAccount(req.targetAccountId());

        PaymentGuardContext guardCtx = new PaymentGuardContext(
                principal, req.sourceAccountId(), req.targetAccountId(),
                req.amount(), req.currency(), req.railType(), source, target
        );
        guardChain.execute(guardCtx);

        UUID sagaId = UUID.randomUUID();
        String corrId = Optional.ofNullable(MDC.get("correlationId"))
                .filter(s -> !s.isBlank())
                .orElse("SAGA-" + sagaId.toString().substring(0, 8));
        BigDecimal feeAmount = calculateRailFee(req.amount(), req.railType());
        Instant now = Instant.now();

        PaymentSagaEntity saga = new PaymentSagaEntity(
                sagaId,
                idempotencyKey,
                corrId,
                principal.userId(),
                source.id(),
                target.id(),
                source.accountNumber(),
                target.accountNumber(),
                source.institutionCode(),
                target.institutionCode(),
                req.amount().setScale(4, RoundingMode.HALF_UP),
                feeAmount,
                req.currency(),
                req.railType(),
                SagaState.INITIATED,
                now
        );
        saga.advanceTo(SagaState.GUARDS_PASSED);

        ReserveFundsResponse reservation = downstreamClients.reserveFunds(new ReserveFundsRequest(
                sagaId,
                "RES-" + sagaId,
                corrId,
                source.id(),
                target.id(),
                saga.getAmount(),
                req.currency(),
                PiiMaskingUtil.maskEmail(principal.email())
        ));

        saga.setClearingShardIndex(reservation.clearingShardIndex());
        saga.setReservationJournalId(reservation.journalId());
        saga.advanceTo(SagaState.FUNDS_RESERVED);
        sagaRepository.save(saga);

        OutboxEventEntity outbox = new OutboxEventEntity(
                UUID.randomUUID(),
                sagaId,
                "SUBMIT_CLEARING",
                serializeJson(new OutboxPayload(sagaId, PiiMaskingUtil.maskEmail(principal.email()))),
                now
        );
        outboxRepository.save(outbox);

        SagaView view = SagaView.from(saga, false);
        idempotencyRepository.save(new IdempotencyRecordEntity(
                idempotencyKey,
                principal.userId(),
                requestHash,
                201,
                serializeJson(view),
                now
        ));

        return view;
    }

    @Transactional(readOnly = true)
    public List<SagaView> listSagas(AuthenticatedPrincipal principal) {
        List<PaymentSagaEntity> list = isPrivileged(principal.role())
                ? sagaRepository.findTop50ByOrderByCreatedAtDesc()
                : sagaRepository.findByInitiatorUserIdOrderByCreatedAtDesc(principal.userId());
        return list.stream().map(s -> SagaView.from(s, false)).toList();
    }

    @Transactional(readOnly = true)
    public SagaView getSaga(UUID sagaId, AuthenticatedPrincipal principal) {
        PaymentSagaEntity saga = sagaRepository.findById(sagaId)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Saga not found"));
        if (!isPrivileged(principal.role()) && !principal.userId().equals(saga.getInitiatorUserId())) {
            throw new DomainException(ErrorCode.FORBIDDEN_RESOURCE, "Access denied to this saga");
        }
        return SagaView.from(saga, false);
    }

    @Transactional(readOnly = true)
    public List<OutboxEventView> listOutbox() {
        return outboxRepository.findTop50ByOrderByCreatedAtDesc().stream()
                .map(OutboxEventView::from)
                .toList();
    }

    @Transactional
    public void handleNettedBatchSettled(NettedBatchCallbackPayload payload) {
        if (payload == null || payload.sagaIds() == null) {
            return;
        }
        for (UUID sagaId : payload.sagaIds()) {
            sagaRepository.findById(sagaId).ifPresent(saga -> {
                if (!saga.getState().isTerminal() && saga.getState().canTransitionTo(SagaState.SETTLED)) {
                    saga.setSettlementJournalId(payload.settlementJournalId());
                    saga.advanceTo(SagaState.SETTLED);
                    sagaRepository.save(saga);
                }
            });
        }
    }

    public static BigDecimal calculateRailFee(BigDecimal amount, RailType railType) {
        BigDecimal rate = switch (railType) {
            case RTGS_INSTANT -> new BigDecimal("0.0050");
            case CROSS_RAIL_ACH -> new BigDecimal("0.0020");
            case MULTILATERAL_NETTED -> new BigDecimal("0.0010");
        };
        BigDecimal computed = amount.multiply(rate).setScale(4, RoundingMode.HALF_UP);
        BigDecimal cap = amount.multiply(new BigDecimal("0.1000")).setScale(4, RoundingMode.HALF_UP);
        return computed.min(cap);
    }

    public static String computeRequestHash(InitiatePaymentRequest req) {
        String canonical = req.sourceAccountId() + "|"
                + req.targetAccountId() + "|"
                + req.amount().stripTrailingZeros().toPlainString() + "|"
                + req.currency().name() + "|"
                + req.railType().name();
        return DigestUtil.sha256Hex(canonical);
    }

    private String serializeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("JSON serialization failed", ex);
        }
    }

    private SagaView deserializeView(String json) {
        try {
            return objectMapper.readValue(json, SagaView.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cached idempotency payload corrupt", ex);
        }
    }

    private static boolean isPrivileged(Role role) {
        return role == Role.ADMIN || role == Role.OPERATOR || role == Role.AUDITOR;
    }

    public record OutboxPayload(UUID sagaId, String actorMasked) {
    }
}
