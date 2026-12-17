package com.settlegrid.orchestrator.web;

import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import com.settlegrid.orchestrator.saga.OutboxRelayScheduler;
import com.settlegrid.orchestrator.saga.SagaDtos.InitiatePaymentRequest;
import com.settlegrid.orchestrator.saga.SagaDtos.OutboxEventView;
import com.settlegrid.orchestrator.saga.SagaDtos.SagaView;
import com.settlegrid.orchestrator.saga.SagaOrchestrationService;
import com.settlegrid.orchestrator.triage.IncidentTriageService;
import com.settlegrid.orchestrator.triage.IncidentTriageService.TriageReport;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class PaymentSagaController {
    private final SagaOrchestrationService sagaService;
    private final OutboxRelayScheduler outboxRelayScheduler;
    private final IncidentTriageService triageService;

    public PaymentSagaController(
            SagaOrchestrationService sagaService,
            OutboxRelayScheduler outboxRelayScheduler,
            IncidentTriageService triageService
    ) {
        this.sagaService = sagaService;
        this.outboxRelayScheduler = outboxRelayScheduler;
        this.triageService = triageService;
    }

    @PostMapping("/payments")
    public ResponseEntity<SagaView> initiatePayment(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody InitiatePaymentRequest request
    ) {
        SagaView created = sagaService.initiatePayment(principal, idempotencyKey, request);
        if (!created.idempotentReplay()) {
            outboxRelayScheduler.pollAndDispatch();
            SagaView refreshed = sagaService.getSaga(created.id(), principal);
            return ResponseEntity.status(HttpStatus.CREATED).body(refreshed);
        }
        return ResponseEntity.ok(created);
    }

    @GetMapping("/sagas")
    public List<SagaView> listSagas(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return sagaService.listSagas(principal);
    }

    @GetMapping("/sagas/{sagaId}")
    public SagaView getSaga(
            @PathVariable UUID sagaId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return sagaService.getSaga(sagaId, principal);
    }

    @GetMapping("/sagas/outbox")
    public List<OutboxEventView> listOutbox() {
        return sagaService.listOutbox();
    }

    @PostMapping("/sagas/outbox/{outboxId}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void replayOutbox(@PathVariable UUID outboxId) {
        outboxRelayScheduler.replayDeadLetter(outboxId);
        outboxRelayScheduler.pollAndDispatch();
    }

    @PostMapping("/triage/sagas/{sagaId}")
    public TriageReport triageSaga(@PathVariable UUID sagaId) {
        return triageService.analyzeSaga(sagaId);
    }
}
