package com.settlegrid.clearing;

import com.settlegrid.clearing.netting.MultilateralNettingService;
import com.settlegrid.clearing.rail.ClearingSwitchService;
import com.settlegrid.clearing.security.ClearingSecurityConfig;
import com.settlegrid.clearing.web.ChaosAndClearingController;
import com.settlegrid.clearing.web.NettingController;
import com.settlegrid.clearing.web.WebhookController;
import com.settlegrid.clearing.webhook.WebhookService;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.security.JwtClaimsCodec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {NettingController.class, ChaosAndClearingController.class, WebhookController.class})
@Import(ClearingSecurityConfig.class)
@TestPropertySource(properties = {
        "settlegrid.security.jwt-secret=SettleGridTestJwtSigningSecretKey32PlusBytes!",
        "settlegrid.security.jwt-issuer=settlegrid-orchestrator",
        "settlegrid.security.jwt-audience=settlegrid-api",
        "settlegrid.security.internal-service-secret=SettleGridTestInternalServiceSecret32PlusBytes!"
})
class ClearingSecurityWebMvcTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtClaimsCodec jwtCodec;

    @MockitoBean
    private MultilateralNettingService nettingService;
    @MockitoBean
    private ClearingSwitchService clearingSwitchService;
    @MockitoBean
    private WebhookService webhookService;

    @Test
    void customerCannotExecuteNettingMutateChaosOrInspectClearingInstructions() throws Exception {
        String customerJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "alice@s.dev", Role.CUSTOMER, "INST_A", 300, Instant.now());

        mockMvc.perform(post("/api/v1/netting/execute?currency=USD")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/clearing/instructions")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/webhooks/deliveries")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/chaos")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"injectTimeout\":true,\"injectRejection\":false,\"injectDuplicateCallback\":false,"
                                + "\"simulatedLatencyMs\":0,\"rejectionReasonCode\":\"AC04\"}"))
                .andExpect(status().isForbidden());

        String auditorJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "aud@s.dev", Role.AUDITOR, "INST_C", 300, Instant.now());
        mockMvc.perform(get("/api/v1/clearing/instructions")
                        .header("Authorization", "Bearer " + auditorJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/webhooks/deliveries")
                        .header("Authorization", "Bearer " + auditorJwt))
                .andExpect(status().isOk());

        String operatorJwt = jwtCodec.issueAccessToken(
                UUID.randomUUID(), "op@s.dev", Role.OPERATOR, "INST_B", 300, Instant.now());
        mockMvc.perform(post("/api/v1/netting/execute?currency=USD")
                        .header("Authorization", "Bearer " + operatorJwt))
                .andExpect(status().isOk());
    }
}
