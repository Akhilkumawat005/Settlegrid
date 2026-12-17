package com.settlegrid.clearing.netting;

import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.clearing.domain.NettingBatchEntity;
import com.settlegrid.clearing.domain.NettingSettlementLegEntity;
import com.settlegrid.clearing.netting.NettingModels.DirectedObligation;
import com.settlegrid.clearing.netting.NettingModels.NetTransferLeg;
import com.settlegrid.clearing.netting.NettingModels.NettingResult;
import com.settlegrid.clearing.repository.ClearingInstructionRepository;
import com.settlegrid.clearing.repository.NettingBatchRepository;
import com.settlegrid.clearing.repository.NettingSettlementLegRepository;
import com.settlegrid.clearing.webhook.WebhookService;
import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.dto.LedgerDtos.BatchNetSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.NettedSagaFinalization;
import com.settlegrid.contracts.dto.LedgerDtos.SettlementJournalResponse;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.security.ServiceAuthTokenUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Coordinates multilateral liquidity netting preview and atomic batch settlement
 * across clearing-netting-service, ledger-service, and orchestrator-service.
 */
@Service
public class MultilateralNettingService {
    private static final Logger log = LoggerFactory.getLogger(MultilateralNettingService.class);

    private final ClearingInstructionRepository instructionRepository;
    private final NettingBatchRepository batchRepository;
    private final NettingSettlementLegRepository legRepository;
    private final GreedyMinTransferNettingStrategy multilateralStrategy;
    private final BilateralOffsetNettingStrategy bilateralStrategy;
    private final WebhookService webhookService;
    private final RestClient restClient;
    private final String ledgerBaseUrl;
    private final String orchestratorBaseUrl;
    private final String internalServiceSecret;

    public MultilateralNettingService(
            ClearingInstructionRepository instructionRepository,
            NettingBatchRepository batchRepository,
            NettingSettlementLegRepository legRepository,
            GreedyMinTransferNettingStrategy multilateralStrategy,
            BilateralOffsetNettingStrategy bilateralStrategy,
            WebhookService webhookService,
            @Value("${settlegrid.clients.ledger-base-url}") String ledgerBaseUrl,
            @Value("${settlegrid.clients.orchestrator-base-url}") String orchestratorBaseUrl,
            @Value("${settlegrid.security.internal-service-secret}") String internalServiceSecret
    ) {
        this.instructionRepository = instructionRepository;
        this.batchRepository = batchRepository;
        this.legRepository = legRepository;
        this.multilateralStrategy = multilateralStrategy;
        this.bilateralStrategy = bilateralStrategy;
        this.webhookService = webhookService;
        this.ledgerBaseUrl = ledgerBaseUrl;
        this.orchestratorBaseUrl = orchestratorBaseUrl;
        this.internalServiceSecret = internalServiceSecret;
        this.restClient = RestClient.builder().build();
    }

    @Transactional(readOnly = true)
    public NettingPreview previewQueue(CurrencyCode currency) {
        List<ClearingInstructionEntity> queued = instructionRepository
                .findByStatusAndCurrencyOrderByCreatedAtAsc(ClearingStatus.QUEUED_FOR_NETTING, currency);
        List<DirectedObligation> obligations = queued.stream()
                .map(i -> new DirectedObligation(i.getSourceInstitution(), i.getTargetInstitution(), i.getAmount()))
                .toList();

        NettingResult multilateral = multilateralStrategy.compute(obligations);
        NettingResult bilateral = bilateralStrategy.compute(obligations);

        return new NettingPreview(
                currency,
                obligations,
                multilateral,
                bilateral,
                queued.stream().map(ClearingInstructionEntity::getSagaId).toList()
        );
    }

    @Transactional
    public NettingBatchSummary executeBatch(CurrencyCode currency, String executedByMasked) {
        List<ClearingInstructionEntity> queued = instructionRepository
                .findByStatusAndCurrencyOrderByCreatedAtAsc(ClearingStatus.QUEUED_FOR_NETTING, currency);
        if (queued.isEmpty()) {
            throw new DomainException(ErrorCode.INVALID_REQUEST,
                    "No obligations currently queued for multilateral netting in " + currency);
        }

        List<DirectedObligation> obligations = queued.stream()
                .map(i -> new DirectedObligation(i.getSourceInstitution(), i.getTargetInstitution(), i.getAmount()))
                .toList();

        NettingResult multilateral = multilateralStrategy.compute(obligations);
        NettingResult bilateral = bilateralStrategy.compute(obligations);

        UUID batchId = UUID.randomUUID();
        String corrId = "NET-" + batchId.toString().substring(0, 8);
        List<NettedSagaFinalization> sagaFinalizations = queued.stream()
                .map(i -> new NettedSagaFinalization(
                        i.getSagaId(),
                        i.getSourceAccountId(),
                        i.getTargetAccountId(),
                        i.getClearingShardIndex(),
                        i.getAmount().subtract(i.getFeeAmount()),
                        i.getFeeAmount()
                ))
                .toList();

        BatchNetSettlementRequest ledgerReq = new BatchNetSettlementRequest(
                batchId,
                "NETTING-" + batchId,
                corrId,
                currency,
                sagaFinalizations,
                executedByMasked
        );

        String svcToken = ServiceAuthTokenUtil.issueToken(
                "clearing-netting-service", internalServiceSecret, Instant.now());

        SettlementJournalResponse journalResp = restClient.post()
                .uri(ledgerBaseUrl + "/internal/ledger/batch-net-settle")
                .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, svcToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(ledgerReq)
                .retrieve()
                .body(SettlementJournalResponse.class);

        UUID journalId = journalResp != null ? journalResp.journalId() : null;
        Instant now = Instant.now();

        NettingBatchEntity batch = new NettingBatchEntity(
                batchId,
                currency,
                multilateral.algorithmCode(),
                multilateral.obligationCount(),
                multilateral.grossVolume(),
                multilateral.netTransferCount(),
                multilateral.netVolume(),
                multilateral.liquiditySavingsPct(),
                bilateral.netTransferCount(),
                bilateral.netVolume(),
                multilateral.zeroSumVerified(),
                journalId,
                executedByMasked,
                now
        );
        batchRepository.save(batch);

        List<NettingSettlementLegEntity> legEntities = multilateral.legs().stream()
                .map(l -> new NettingSettlementLegEntity(
                        UUID.randomUUID(), batchId, l.payerInstitution(), l.receiverInstitution(), l.amount(), currency))
                .toList();
        legRepository.saveAll(legEntities);

        for (ClearingInstructionEntity instr : queued) {
            instr.setStatus(ClearingStatus.NETTED_SETTLED);
            instr.setPacs002Code("ACSC");
            instr.setNettingBatchId(batchId);
        }
        instructionRepository.saveAll(queued);

        notifyOrchestratorNetted(queued.stream().map(ClearingInstructionEntity::getSagaId).toList(), journalId, svcToken);
        webhookService.dispatchEvent("NETTING_BATCH_SETTLED", corrId,
                Map.of("batchId", batchId.toString(), "currency", currency.name(),
                        "grossVolume", multilateral.grossVolume().toPlainString(),
                        "netVolume", multilateral.netVolume().toPlainString(),
                        "liquiditySavingsPct", multilateral.liquiditySavingsPct().toPlainString()));

        return toSummary(batch, multilateral.legs());
    }

    @Transactional(readOnly = true)
    public List<NettingBatchSummary> listBatches() {
        return batchRepository.findTop20ByOrderByCreatedAtDesc().stream()
                .map(b -> toSummary(b, legRepository.findByBatchId(b.getId()).stream()
                        .map(l -> new NetTransferLeg(l.getPayerInstitution(), l.getReceiverInstitution(), l.getAmount()))
                        .toList()))
                .toList();
    }

    private void notifyOrchestratorNetted(List<UUID> sagaIds, UUID journalId, String svcToken) {
        try {
            restClient.post()
                    .uri(orchestratorBaseUrl + "/internal/sagas/netted-settled")
                    .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, svcToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new NettedBatchCallbackPayload(sagaIds, journalId))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed callback to orchestrator for netted batch sagas={}: {}", sagaIds.size(), ex.getMessage());
        }
    }

    private static NettingBatchSummary toSummary(NettingBatchEntity b, List<NetTransferLeg> legs) {
        return new NettingBatchSummary(
                b.getId(), b.getCurrency(), b.getAlgorithmUsed(), b.getObligationCount(),
                b.getGrossVolume(), b.getNetTransferCount(), b.getNetVolume(), b.getLiquiditySavingsPct(),
                b.getBilateralTransferCount(), b.getBilateralVolume(), b.isZeroSumVerified(),
                b.getLedgerJournalId(), b.getExecutedBy(), b.getCreatedAt(), legs
        );
    }

    public record NettedBatchCallbackPayload(List<UUID> sagaIds, UUID settlementJournalId) {
    }

    public record NettingPreview(
            CurrencyCode currency,
            List<DirectedObligation> grossObligations,
            NettingResult multilateralResult,
            NettingResult bilateralBaseline,
            List<UUID> queuedSagaIds
    ) {
    }

    public record NettingBatchSummary(
            UUID batchId,
            CurrencyCode currency,
            String algorithmUsed,
            int obligationCount,
            BigDecimal grossVolume,
            int netTransferCount,
            BigDecimal netVolume,
            BigDecimal liquiditySavingsPct,
            int bilateralTransferCount,
            BigDecimal bilateralVolume,
            boolean zeroSumVerified,
            UUID ledgerJournalId,
            String executedBy,
            Instant createdAt,
            List<NetTransferLeg> netSettlementLegs
    ) {
    }
}
