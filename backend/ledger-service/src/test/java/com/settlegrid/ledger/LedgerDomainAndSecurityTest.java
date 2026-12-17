package com.settlegrid.ledger;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.dto.LedgerDtos.CompensateReservationRequest;
import com.settlegrid.contracts.dto.LedgerDtos.FinalizeSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsRequest;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.ledger.domain.AccountEntity;
import com.settlegrid.ledger.domain.AccountStatus;
import com.settlegrid.ledger.domain.AccountType;
import com.settlegrid.ledger.domain.AuditLogEntity;
import com.settlegrid.ledger.domain.JournalTransactionEntity;
import com.settlegrid.ledger.domain.LedgerPostingEntity;
import com.settlegrid.ledger.domain.PostingDirection;
import com.settlegrid.ledger.repository.AccountRepository;
import com.settlegrid.ledger.repository.AuditLogRepository;
import com.settlegrid.ledger.repository.JournalTransactionRepository;
import com.settlegrid.ledger.repository.LedgerPostingRepository;
import com.settlegrid.ledger.service.AuditChainLockProvider;
import com.settlegrid.ledger.service.AuditChainService;
import com.settlegrid.ledger.service.HotAccountShardRouter;
import com.settlegrid.ledger.service.LedgerPostingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerDomainAndSecurityTest {
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private JournalTransactionRepository journalRepository;
    @Mock
    private LedgerPostingRepository postingRepository;
    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private AuditChainLockProvider lockProvider;

    private AuditChainService auditChainService;
    private LedgerPostingService postingService;
    private HotAccountShardRouter shardRouter;

    @BeforeEach
    void setUp() {
        shardRouter = new HotAccountShardRouter(8);
        auditChainService = new AuditChainService(auditLogRepository, lockProvider);
        postingService = new LedgerPostingService(
                accountRepository, journalRepository, postingRepository, shardRouter, auditChainService);
        lenient().when(journalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(auditLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void hotShardRouterDistributesAcrossMultipleShards() {
        Set<Integer> shards = new HashSet<>();
        for (int i = 0; i < 64; i++) {
            int s = shardRouter.resolveShard("CORR-" + UUID.randomUUID());
            assertTrue(s >= 0 && s < 8);
            shards.add(s);
        }
        assertTrue(shards.size() >= 6, "Expected balanced distribution across 8 shards");
    }

    @Test
    void auditChainDetectsRecordTampering() {
        String h1 = AuditChainService.computeChainHash(
                1L, "FUNDS_RESERVED", "a***@s.dev", "C-1", "payloadHash1", AuditChainService.GENESIS_HASH);
        AuditLogEntity e1 = new AuditLogEntity(
                UUID.randomUUID(), 1L, "FUNDS_RESERVED", "a***@s.dev", "C-1",
                "payloadHash1", AuditChainService.GENESIS_HASH, h1, Instant.now());

        String h2 = AuditChainService.computeChainHash(
                2L, "SETTLEMENT_FINALIZED", "a***@s.dev", "C-1", "payloadHash2", h1);
        // Tamper payloadHash2 -> tamperedHash while keeping h2
        AuditLogEntity e2Tampered = new AuditLogEntity(
                UUID.randomUUID(), 2L, "SETTLEMENT_FINALIZED", "a***@s.dev", "C-1",
                "TAMPERED_HASH", h1, h2, Instant.now());

        when(auditLogRepository.findAllByOrderBySeqNumAsc()).thenReturn(List.of(e1, e2Tampered));

        AuditChainService.AuditVerificationReport report = auditChainService.verifyChain();
        assertFalse(report.valid());
        assertEquals(2L, report.firstBrokenSeqNum());
        assertTrue(report.summary().contains("tampering detected"));
    }

    @Test
    void reserveFinalizeAndCompensateMaintainZeroSumAccounting() {
        UUID srcId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID dstId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID clearingId = UUID.fromString("00000000-0000-0000-0000-000000000003");
        UUID feeId = UUID.fromString("00000000-0000-0000-0000-000000000004");
        int shardIdx = shardRouter.resolveShard("CORR-100");
        int feeIdx = shardRouter.resolveShard("CORR-100:fee");

        AccountEntity src = new AccountEntity(srcId, "SG-SRC", UUID.randomUUID(), "INST_A",
                AccountType.CUSTOMER, null, CurrencyCode.USD, new BigDecimal("500.0000"),
                BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());
        AccountEntity dst = new AccountEntity(dstId, "SG-DST", UUID.randomUUID(), "INST_B",
                AccountType.MERCHANT, null, CurrencyCode.USD, new BigDecimal("100.0000"),
                BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());
        AccountEntity clearing = new AccountEntity(clearingId, "SYS-CLR-S" + shardIdx, null, "SYS",
                AccountType.SYSTEM_CLEARING_SHARD, shardIdx, CurrencyCode.USD,
                BigDecimal.ZERO.setScale(4), BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());
        AccountEntity fee = new AccountEntity(feeId, "SYS-FEE-S" + feeIdx, null, "SYS",
                AccountType.SYSTEM_FEE_SHARD, feeIdx, CurrencyCode.USD,
                BigDecimal.ZERO.setScale(4), BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());

        when(accountRepository.findShardAccountId(
                AccountType.SYSTEM_CLEARING_SHARD, CurrencyCode.USD, shardIdx))
                .thenReturn(Optional.of(clearingId));
        when(accountRepository.findShardAccountId(
                AccountType.SYSTEM_FEE_SHARD, CurrencyCode.USD, feeIdx))
                .thenReturn(Optional.of(feeId));
        when(accountRepository.findAllByIdInOrderByIdAscForUpdate(anyCollection())).thenAnswer(inv -> {
            List<UUID> requested = new ArrayList<>(inv.getArgument(0));
            List<AccountEntity> all = List.of(src, dst, clearing, fee);
            return all.stream().filter(a -> requested.contains(a.getId())).toList();
        });

        UUID sagaId = UUID.randomUUID();
        postingService.reserveFunds(new ReserveFundsRequest(
                sagaId, "RES-1", "CORR-100", srcId, dstId,
                new BigDecimal("100.0000"), CurrencyCode.USD, "a***@s.dev"
        ));

        assertEquals(0, new BigDecimal("400.0000").compareTo(src.getBalance()));
        assertEquals(0, new BigDecimal("100.0000").compareTo(src.getReservedBalance()));
        assertEquals(0, new BigDecimal("100.0000").compareTo(clearing.getBalance()));

        postingService.finalizeSettlement(new FinalizeSettlementRequest(
                sagaId, "FIN-1", "CORR-100", srcId, dstId, shardIdx,
                new BigDecimal("99.5000"), new BigDecimal("0.5000"), CurrencyCode.USD, "a***@s.dev"
        ));

        assertEquals(0, BigDecimal.ZERO.compareTo(src.getReservedBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(clearing.getBalance()));
        assertEquals(0, new BigDecimal("199.5000").compareTo(dst.getBalance()));
        assertEquals(0, new BigDecimal("0.5000").compareTo(fee.getBalance()));

        // Verify reverse compensation on a fresh reservation
        postingService.reserveFunds(new ReserveFundsRequest(
                sagaId, "RES-2", "CORR-100", srcId, dstId,
                new BigDecimal("50.0000"), CurrencyCode.USD, "a***@s.dev"
        ));
        postingService.compensateReservation(new CompensateReservationRequest(
                sagaId, "CMP-2", "CORR-100", srcId, shardIdx,
                new BigDecimal("50.0000"), CurrencyCode.USD, "Timeout rollback", "a***@s.dev"
        ));
        assertEquals(0, new BigDecimal("400.0000").compareTo(src.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(clearing.getBalance()));

        ArgumentCaptor<List<LedgerPostingEntity>> postingsCaptor = ArgumentCaptor.forClass(List.class);
        verify(postingRepository, org.mockito.Mockito.atLeast(3)).saveAll(postingsCaptor.capture());
        for (List<LedgerPostingEntity> batch : postingsCaptor.getAllValues()) {
            BigDecimal deb = batch.stream().filter(p -> p.getDirection() == PostingDirection.DEBIT)
                    .map(LedgerPostingEntity::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal cred = batch.stream().filter(p -> p.getDirection() == PostingDirection.CREDIT)
                    .map(LedgerPostingEntity::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEquals(0, deb.compareTo(cred), "Every journal must satisfy DEBIT == CREDIT");
        }
    }

    @Test
    void reserveRejectsInsufficientBalance() {
        UUID srcId = UUID.fromString("00000000-0000-0000-0000-000000000011");
        UUID dstId = UUID.fromString("00000000-0000-0000-0000-000000000012");
        UUID clearingId = UUID.fromString("00000000-0000-0000-0000-000000000013");
        int shardIdx = shardRouter.resolveShard("CORR-LOW");

        AccountEntity src = new AccountEntity(srcId, "SG-LOW", UUID.randomUUID(), "INST_A",
                AccountType.CUSTOMER, null, CurrencyCode.USD, new BigDecimal("10.0000"),
                BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());
        AccountEntity dst = new AccountEntity(dstId, "SG-DST2", UUID.randomUUID(), "INST_B",
                AccountType.MERCHANT, null, CurrencyCode.USD, BigDecimal.ZERO.setScale(4),
                BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());
        AccountEntity clearing = new AccountEntity(clearingId, "SYS-CLR-LOW", null, "SYS",
                AccountType.SYSTEM_CLEARING_SHARD, shardIdx, CurrencyCode.USD,
                BigDecimal.ZERO.setScale(4), BigDecimal.ZERO.setScale(4), AccountStatus.ACTIVE, Instant.now());

        when(accountRepository.findShardAccountId(
                AccountType.SYSTEM_CLEARING_SHARD, CurrencyCode.USD, shardIdx))
                .thenReturn(Optional.of(clearingId));
        when(accountRepository.findAllByIdInOrderByIdAscForUpdate(anyCollection()))
                .thenReturn(List.of(src, dst, clearing));

        DomainException ex = assertThrows(DomainException.class, () ->
                postingService.reserveFunds(new ReserveFundsRequest(
                        UUID.randomUUID(), "RES-LOW", "CORR-LOW", srcId, dstId,
                        new BigDecimal("200.0000"), CurrencyCode.USD, "a***@s.dev"
                )));
        assertEquals(ErrorCode.INSUFFICIENT_FUNDS, ex.getErrorCode());
    }

    @Test
    void prodSecretGuardRejectsDevDefaultsAndAllowsRotatedSecrets() {
        var guardBad = new com.settlegrid.ledger.security.ProdSecretGuard(
                "SettleGridLocalJwtSigningKeyMustBeAtLeast32BytesLong!",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedDbPass999!"
        );
        assertThrows(IllegalStateException.class, guardBad::validateProductionReadiness);

        var guardOk = new com.settlegrid.ledger.security.ProdSecretGuard(
                "RotatedProdJwtSecretKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedDbPass999!"
        );
        guardOk.validateProductionReadiness();
    }
}
