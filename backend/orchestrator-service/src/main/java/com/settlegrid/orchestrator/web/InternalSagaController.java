package com.settlegrid.orchestrator.web;

import com.settlegrid.orchestrator.saga.SagaDtos.NettedBatchCallbackPayload;
import com.settlegrid.orchestrator.saga.SagaOrchestrationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/sagas")
public class InternalSagaController {
    private final SagaOrchestrationService sagaService;

    public InternalSagaController(SagaOrchestrationService sagaService) {
        this.sagaService = sagaService;
    }

    @PostMapping("/netted-settled")
    public void markNettedSettled(@RequestBody NettedBatchCallbackPayload payload) {
        sagaService.handleNettedBatchSettled(payload);
    }
}
