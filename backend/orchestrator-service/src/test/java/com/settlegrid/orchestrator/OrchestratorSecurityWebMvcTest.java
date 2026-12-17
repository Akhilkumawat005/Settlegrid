package com.settlegrid.orchestrator;

import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.security.JwtClaimsCodec;
import com.settlegrid.contracts.security.ServiceAuthTokenUtil;
import com.settlegrid.orchestrator.saga.OutboxRelayScheduler;
import com.settlegrid.orchestrator.saga.SagaOrchestrationService;
import com.settlegrid.orchestrator.security.OrchestratorSecurityConfig;
import com.settlegrid.orchestrator.security.RedisSecurityService;
import com.settlegrid.orchestrator.triage.IncidentTriageService;
import com.settlegrid.orchestrator.web.InternalSagaController;
import com.settlegrid.orchestrator.web.PaymentSagaController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {PaymentSagaController.class, InternalSagaController.class})
@Import(OrchestratorSecurityConfig.class)
@TestPropertySource(properties = {
        "settlegrid.security.jwt-secret=SettleGridTestJwtSigningSecretKey32PlusBytes!",
        "settlegrid.security.jwt-issuer=settlegrid-orchestrator",
        "settlegrid.security.jwt-audience=settlegrid-api",
        "settlegrid.security.internal-service-secret=SettleGridTestInternalServiceSecret32PlusBytes!"
})
class OrchestratorSecurityWebMvcTest {
    private static final String INTERNAL_SECRET = "SettleGridTestInternalServiceSecret32PlusBytes!";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtClaimsCodec jwtCodec;

    @MockitoBean
    private SagaOrchestrationService sagaService;
    @MockitoBean
    private OutboxRelayScheduler outboxRelayScheduler;
    @MockitoBean
    private IncidentTriageService triageService;
    @MockitoBean
    private RedisSecurityService redisSecurityService;

    @Test
    void enforcesRbacAcrossOutboxTriageAndInternalCallbacks() throws Exception {
        when(redisSecurityService.allowRequest(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);

        mockMvc.perform(get("/api/v1/sagas/outbox")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/internal/sagas/netted-settled")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sagaIds\":[]}"))
                .andExpect(status().isUnauthorized());

        String customerJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "alice@s.dev", Role.CUSTOMER, "INST_ALPHA", 300, Instant.now());
        mockMvc.perform(get("/api/v1/sagas/outbox").header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/triage/sagas/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/sagas/outbox/" + UUID.randomUUID() + "/replay")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        String auditorJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "aud@s.dev", Role.AUDITOR, "INST_GAMMA", 300, Instant.now());
        when(sagaService.listOutbox()).thenReturn(List.of());
        mockMvc.perform(get("/api/v1/sagas/outbox").header("Authorization", "Bearer " + auditorJwt))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/sagas/outbox/" + UUID.randomUUID() + "/replay")
                        .header("Authorization", "Bearer " + auditorJwt))
                .andExpect(status().isForbidden());

        String operatorJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "op@s.dev", Role.OPERATOR, "INST_BETA", 300, Instant.now());
        mockMvc.perform(post("/api/v1/sagas/outbox/" + UUID.randomUUID() + "/replay")
                        .header("Authorization", "Bearer " + operatorJwt))
                .andExpect(status().isAccepted());

        String svcToken = ServiceAuthTokenUtil.issueToken(
                "clearing-netting-service", INTERNAL_SECRET, Instant.now());
        mockMvc.perform(post("/internal/sagas/netted-settled")
                        .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, svcToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sagaIds\":[]}"))
                .andExpect(status().isOk());
    }
}
