package com.settlegrid.ledger;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.dto.LedgerDtos.FinalizeSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsResponse;
import com.settlegrid.ledger.domain.AccountType;
import com.settlegrid.ledger.service.AuditChainService;
import com.settlegrid.ledger.service.LedgerPostingService;
import com.settlegrid.ledger.service.ReconciliationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class LedgerPostgresIT {
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private LedgerPostingService postingService;
    @Autowired
    private ReconciliationService reconciliationService;
    @Autowired
    private AuditChainService auditChainService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void fullDoubleEntryLifecycleAndImmutabilityTriggersWorkOnPostgres() {
        AccountSnapshot alice = postingService.createOrGetAccount(
                UUID.randomUUID(), "IT-ALICE-01", UUID.randomUUID(), "INST_A",
                AccountType.CUSTOMER, CurrencyCode.USD);
        AccountSnapshot bob = postingService.createOrGetAccount(
                UUID.randomUUID(), "IT-BOB-01", UUID.randomUUID(), "INST_B",
                AccountType.MERCHANT, CurrencyCode.USD);

        postingService.fundAccount("IT-FUND-1", "CORR-IT-1", alice.id(),
                new BigDecimal("1000.0000"), CurrencyCode.USD, "it-test");

        UUID sagaId = UUID.randomUUID();
        ReserveFundsResponse res = postingService.reserveFunds(new ReserveFundsRequest(
                sagaId, "IT-RES-1", "CORR-IT-2", alice.id(), bob.id(),
                new BigDecimal("250.0000"), CurrencyCode.USD, "it-test"));
        postingService.finalizeSettlement(new FinalizeSettlementRequest(
                sagaId, "IT-FIN-1", "CORR-IT-2", alice.id(), bob.id(),
                res.clearingShardIndex(), new BigDecimal("248.7500"), new BigDecimal("1.2500"),
                CurrencyCode.USD, "it-test"));

        var report = reconciliationService.runDualLayerReconciliation();
        assertTrue(report.fullyReconciled());
        assertEquals(0, report.driftedAccountCount());
        assertTrue(auditChainService.verifyChain().valid());

        // Verify PostgreSQL trigger blocks UPDATE on immutable ledger_postings
        assertThrows(Exception.class, () ->
                jdbcTemplate.update("UPDATE ledger_schema.ledger_postings SET amount = 9999"));
    }
}
