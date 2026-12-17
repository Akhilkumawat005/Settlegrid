package com.settlegrid.ledger;

import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.security.JwtClaimsCodec;
import com.settlegrid.ledger.security.LedgerSecurityConfig;
import com.settlegrid.ledger.service.AccountService;
import com.settlegrid.ledger.service.AuditChainService;
import com.settlegrid.ledger.service.ReconciliationService;
import com.settlegrid.ledger.web.LedgerPublicController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = LedgerPublicController.class)
@Import(LedgerSecurityConfig.class)
@TestPropertySource(properties = {
        "settlegrid.security.jwt-secret=SettleGridTestJwtSigningSecretKey32PlusBytes!",
        "settlegrid.security.jwt-issuer=settlegrid-orchestrator",
        "settlegrid.security.jwt-audience=settlegrid-api",
        "settlegrid.security.internal-service-secret=SettleGridTestInternalServiceSecret32PlusBytes!"
})
class LedgerSecurityWebMvcTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtClaimsCodec jwtCodec;

    @MockitoBean
    private AccountService accountService;
    @MockitoBean
    private ReconciliationService reconciliationService;
    @MockitoBean
    private AuditChainService auditChainService;

    @Test
    void rejectsUnauthenticatedAndEnforcesRbacOnReconciliationAndAudit() throws Exception {
        mockMvc.perform(get("/api/v1/reconciliation")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/internal/ledger/accounts/" + UUID.randomUUID())).andExpect(status().isUnauthorized());

        String customerJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "alice@s.dev", Role.CUSTOMER, "INST_A", 300, Instant.now());
        mockMvc.perform(get("/api/v1/reconciliation").header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit/verify").header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        when(accountService.listDirectoryTargets()).thenReturn(List.of());
        mockMvc.perform(get("/api/v1/accounts/directory").header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isOk());

        String auditorJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "auditor@s.dev", Role.AUDITOR, "INST_G", 300, Instant.now());
        mockMvc.perform(get("/api/v1/audit/logs").header("Authorization", "Bearer " + auditorJwt))
                .andExpect(status().isOk());
    }
}
