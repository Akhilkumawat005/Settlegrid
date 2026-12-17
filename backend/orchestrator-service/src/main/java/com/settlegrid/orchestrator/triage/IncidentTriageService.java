package com.settlegrid.orchestrator.triage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.security.PiiMaskingUtil;
import com.settlegrid.orchestrator.domain.OutboxEventEntity;
import com.settlegrid.orchestrator.domain.PaymentSagaEntity;
import com.settlegrid.orchestrator.repository.OutboxEventRepository;
import com.settlegrid.orchestrator.repository.PaymentSagaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Privacy-safe, read-only Saga root-cause analyzer. Runs deterministic classification locally
 * and optionally enriches with Google Gemini when GEMINI_API_KEY is configured.
 */
@Service
public class IncidentTriageService {
    private final PaymentSagaRepository sagaRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final String geminiApiKey;
    private final String geminiModel;
    private final HttpClient httpClient;

    public IncidentTriageService(
            PaymentSagaRepository sagaRepository,
            OutboxEventRepository outboxRepository,
            ObjectMapper objectMapper,
            @Value("${settlegrid.gemini.api-key:}") String geminiApiKey,
            @Value("${settlegrid.gemini.model:gemini-3.8-flash}") String geminiModel
    ) {
        this.sagaRepository = sagaRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.geminiApiKey = geminiApiKey != null ? geminiApiKey.trim() : "";
        this.geminiModel = geminiModel != null && !geminiModel.isBlank() ? geminiModel.trim() : "gemini-3.8-flash";
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    }

    @Transactional(readOnly = true)
    public TriageReport analyzeSaga(UUID sagaId) {
        PaymentSagaEntity saga = sagaRepository.findById(sagaId)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Saga not found"));
        List<OutboxEventEntity> outbox = outboxRepository.findByAggregateIdOrderByCreatedAtAsc(sagaId);

        String deterministicClass = classifyDeterministic(saga, outbox);
        String maskedSummary = buildRedactedContext(saga, outbox);
        String deterministicPlan = buildDeterministicRecommendation(saga, deterministicClass);

        if (geminiApiKey.isEmpty()) {
            return new TriageReport(
                    sagaId,
                    deterministicClass,
                    "DETERMINISTIC_LOCAL",
                    deterministicPlan,
                    maskedSummary,
                    true,
                    Instant.now()
            );
        }

        try {
            String geminiText = callGemini(deterministicClass, maskedSummary);
            return new TriageReport(
                    sagaId,
                    deterministicClass,
                    "GEMINI_" + geminiModel,
                    geminiText,
                    maskedSummary,
                    true,
                    Instant.now()
            );
        } catch (Exception ex) {
            return new TriageReport(
                    sagaId,
                    deterministicClass,
                    "DETERMINISTIC_FALLBACK",
                    deterministicPlan + " (Gemini unavailable: " + ex.getClass().getSimpleName() + ")",
                    maskedSummary,
                    true,
                    Instant.now()
            );
        }
    }

    private String classifyDeterministic(PaymentSagaEntity saga, List<OutboxEventEntity> outbox) {
        return switch (saga.getState()) {
            case COMPENSATED -> "RAIL_FAULT_COMPENSATED_CLEANLY";
            case COMPENSATING -> "COMPENSATION_IN_PROGRESS";
            case BATCH_QUEUED -> "AWAITING_MULTILATERAL_NETTING_WINDOW";
            case SETTLED -> "SETTLED_HEALTHY";
            case FAILED -> "PRE_RESERVATION_OR_TERMINAL_FAILURE";
            default -> outbox.stream().anyMatch(o -> o.getAttemptCount() > 0)
                    ? "OUTBOX_RETRY_BACKOFF_ACTIVE"
                    : "SAGA_IN_FLIGHT";
        };
    }

    private String buildDeterministicRecommendation(PaymentSagaEntity saga, String classification) {
        return switch (classification) {
            case "RAIL_FAULT_COMPENSATED_CLEANLY" ->
                    "Clearing failed with code [" + saga.getFailureCode()
                    + "]. Funds reservation (" + saga.getReservationJournalId()
                    + ") was deterministically reversed via compensating journal ("
                    + saga.getCompensationJournalId() + "). Zero net balance drift; safe to inspect rail chaos config.";
            case "AWAITING_MULTILATERAL_NETTING_WINDOW" ->
                    "Obligation queued on MULTILATERAL_NETTED rail between "
                    + saga.getSourceInstitution() + " and " + saga.getTargetInstitution()
                    + ". Execute next netting batch to settle atomically.";
            case "SETTLED_HEALTHY" ->
                    "Saga settled normally on " + saga.getRailType()
                    + " via shard S" + saga.getClearingShardIndex()
                    + " (journal " + saga.getSettlementJournalId() + ").";
            default ->
                    "Saga is in state " + saga.getState() + ". Inspect outbox attempts and downstream service health.";
        };
    }

    private String buildRedactedContext(PaymentSagaEntity saga, List<OutboxEventEntity> outbox) {
        String raw = "sagaId=" + saga.getId()
                + ", correlationId=" + saga.getCorrelationId()
                + ", rail=" + saga.getRailType()
                + ", state=" + saga.getState()
                + ", srcInst=" + saga.getSourceInstitution()
                + ", dstInst=" + saga.getTargetInstitution()
                + ", srcAcct=" + PiiMaskingUtil.maskAccountNumber(saga.getSourceAccountNumber())
                + ", dstAcct=" + PiiMaskingUtil.maskAccountNumber(saga.getTargetAccountNumber())
                + ", amount=" + saga.getAmount() + " " + saga.getCurrency()
                + ", shard=" + saga.getClearingShardIndex()
                + ", failureCode=" + saga.getFailureCode()
                + ", failureReason=" + PiiMaskingUtil.redactFreeText(saga.getFailureReason())
                + ", outboxAttempts=" + outbox.stream().mapToInt(OutboxEventEntity::getAttemptCount).sum();
        return PiiMaskingUtil.redactFreeText(raw);
    }

    private String callGemini(String classification, String maskedSummary) throws Exception {
        String prompt = "You are a Principal Financial Reliability Engineer. Analyze this PII-redacted payment saga "
                + "trace in <= 4 concise bullet points (Root Cause, Accounting Safety, Operator Next Action). "
                + "Classification: " + classification + ". Trace: " + maskedSummary;

        String body = objectMapper.writeValueAsString(Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt))))
        ));
        URI uri = URI.create("https://generativelanguage.googleapis.com/v1beta/models/"
                + geminiModel + ":generateContent");
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", geminiApiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("Gemini HTTP " + resp.statusCode());
        }
        JsonNode root = objectMapper.readTree(resp.body());
        return root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText();
    }

    public record TriageReport(
            UUID sagaId,
            String classification,
            String analyzerMode,
            String analysis,
            String redactedTrace,
            boolean piiRedacted,
            Instant analyzedAt
    ) {
    }
}
