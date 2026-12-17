package com.settlegrid.clearing;

import com.settlegrid.clearing.domain.ChaosConfigEntity;
import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.clearing.netting.BilateralOffsetNettingStrategy;
import com.settlegrid.clearing.netting.GreedyMinTransferNettingStrategy;
import com.settlegrid.clearing.netting.NettingModels.DirectedObligation;
import com.settlegrid.clearing.netting.NettingModels.NettingResult;
import com.settlegrid.clearing.rail.ClearingRailStrategyFactory;
import com.settlegrid.clearing.rail.CrossRailAchStrategy;
import com.settlegrid.clearing.rail.MultilateralNettedRailStrategy;
import com.settlegrid.clearing.rail.RtgsInstantRailStrategy;
import com.settlegrid.clearing.webhook.AesGcmCryptoUtil;
import com.settlegrid.clearing.webhook.SsrfUrlValidator;
import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.iso20022.Iso20022Pacs008;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClearingNettingAlgorithmAndSecurityTest {

    @Test
    void multilateralNettingEliminatesCyclesThatBilateralCannotOffset() {
        // Pure 3-party cycle A -> B -> C -> A ($100 each):
        // Bilateral finds 0 offsets ($300 moved); Multilateral solves in 0 transfers ($0 moved, 100% liquidity saved).
        List<DirectedObligation> cycle = List.of(
                new DirectedObligation("INST_ALPHA", "INST_BETA", new BigDecimal("100.0000")),
                new DirectedObligation("INST_BETA", "INST_GAMMA", new BigDecimal("100.0000")),
                new DirectedObligation("INST_GAMMA", "INST_ALPHA", new BigDecimal("100.0000"))
        );

        GreedyMinTransferNettingStrategy multilateral = new GreedyMinTransferNettingStrategy();
        BilateralOffsetNettingStrategy bilateral = new BilateralOffsetNettingStrategy();

        NettingResult multiRes = multilateral.compute(cycle);
        NettingResult biRes = bilateral.compute(cycle);

        assertEquals(3, biRes.netTransferCount());
        assertEquals(0, new BigDecimal("300.0000").compareTo(biRes.netVolume()));

        assertEquals(0, multiRes.netTransferCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(multiRes.netVolume()));
        assertEquals(0, new BigDecimal("100.0000").compareTo(multiRes.liquiditySavingsPct()));
        assertTrue(multiRes.zeroSumVerified());
    }

    @Test
    void multilateralNettingPreservesExactNetPositionsInComplexGraph() {
        List<DirectedObligation> obligations = List.of(
                new DirectedObligation("INST_ALPHA", "INST_BETA", new BigDecimal("250.0000")),
                new DirectedObligation("INST_BETA", "INST_GAMMA", new BigDecimal("200.0000")),
                new DirectedObligation("INST_GAMMA", "INST_DELTA", new BigDecimal("180.0000")),
                new DirectedObligation("INST_DELTA", "INST_ALPHA", new BigDecimal("150.0000")),
                new DirectedObligation("INST_BETA", "INST_ALPHA", new BigDecimal("40.0000"))
        );

        GreedyMinTransferNettingStrategy strategy = new GreedyMinTransferNettingStrategy();
        NettingResult result = strategy.compute(obligations);

        assertTrue(result.netTransferCount() <= 3, "N=4 nodes must settle in at most N-1=3 legs");
        assertTrue(result.zeroSumVerified());
        assertTrue(result.netVolume().compareTo(result.grossVolume()) < 0);

        Map<String, BigDecimal> recomputed = new TreeMap<>();
        result.legs().forEach(leg -> {
            recomputed.merge(leg.payerInstitution(), leg.amount().negate(), BigDecimal::add);
            recomputed.merge(leg.receiverInstitution(), leg.amount(), BigDecimal::add);
        });
        assertEquals(result.netPositions(), recomputed);
    }

    @Test
    void clearingRailFactoryDispatchesStrategyAndChaosRejection() {
        ClearingRailStrategyFactory factory = new ClearingRailStrategyFactory(List.of(
                new RtgsInstantRailStrategy(),
                new MultilateralNettedRailStrategy(),
                new CrossRailAchStrategy()
        ));

        UUID sagaId = UUID.randomUUID();
        SubmitClearingRequest req = new SubmitClearingRequest(
                sagaId, "CORR-C1", RailType.RTGS_INSTANT, UUID.randomUUID(), UUID.randomUUID(),
                "SG-1", "SG-2", "INST_A", "INST_B", 2,
                new BigDecimal("100.0000"), new BigDecimal("0.5000"), CurrencyCode.USD
        );
        Iso20022Pacs008 pacs008 = new Iso20022Pacs008(
                "PACS-1", sagaId, "INST_ABIC", "SG-1", "INST_BBIC", "SG-2",
                new BigDecimal("100.0000"), CurrencyCode.USD, "RTGS_INSTANT", Instant.now()
        );
        ChaosConfigEntity chaosReject = new ChaosConfigEntity(
                "DEFAULT", false, true, false, 0, "AC04", Instant.now());

        ClearingInstructionEntity instr = factory.resolve(RailType.RTGS_INSTANT)
                .execute(req, pacs008, chaosReject);
        assertEquals(ClearingStatus.REJECTED, instr.getStatus());
        assertEquals("AC04", instr.getPacs002Code());
    }

    @Test
    void aesGcmEncryptsAndSsrfValidatorBlocksInternalTargets() {
        String key = "SettleGridUnitTestAes256Key32Byt";
        String secret = "whsec_live_super_secret_token_value";
        AesGcmCryptoUtil.EncryptedSecret enc = AesGcmCryptoUtil.encrypt(secret, key);

        assertNotEquals(secret, enc.ciphertextB64());
        assertEquals(secret, AesGcmCryptoUtil.decrypt(enc.ciphertextB64(), enc.ivB64(), key));

        for (String blockedUrl : List.of(
                "http://127.0.0.1:8080/hook",
                "http://169.254.169.254/latest/meta-data",
                "http://10.0.0.5/internal",
                "http://192.168.1.10/webhook",
                "http://localhost:8082/internal/ledger",
                "file:///etc/passwd"
        )) {
            DomainException ex = assertThrows(DomainException.class,
                    () -> SsrfUrlValidator.validate(blockedUrl, false));
            assertEquals(ErrorCode.SSRF_TARGET_BLOCKED, ex.getErrorCode());
        }
    }

    @Test
    void prodSecretGuardRejectsDevDefaultsAndAllowsRotatedSecrets() {
        var guardBadSsrf = new com.settlegrid.clearing.security.ProdSecretGuard(
                "RotatedProdJwtSecretKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "Rotated32ByteWebhookMasterKey123",
                "RotatedDbPass999!",
                true
        );
        assertThrows(IllegalStateException.class, guardBadSsrf::validateProductionReadiness);

        var guardOk = new com.settlegrid.clearing.security.ProdSecretGuard(
                "RotatedProdJwtSecretKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "Rotated32ByteWebhookMasterKey123",
                "RotatedDbPass999!",
                false
        );
        guardOk.validateProductionReadiness();
    }
}
