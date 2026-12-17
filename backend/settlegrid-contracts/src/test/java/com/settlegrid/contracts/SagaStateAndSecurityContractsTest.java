package com.settlegrid.contracts;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.SagaState;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.iso20022.Iso20022Pacs008;
import com.settlegrid.contracts.security.PiiMaskingUtil;
import com.settlegrid.contracts.security.ServiceAuthTokenUtil;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SagaStateAndSecurityContractsTest {
    private static final String SECRET = "TestSharedInternalServiceSecretKey32PlusBytes!";

    @Test
    void sagaStateEnforcesLegalTransitionGraph() {
        SagaState state = SagaState.INITIATED
                .transitionTo(SagaState.GUARDS_PASSED)
                .transitionTo(SagaState.FUNDS_RESERVED)
                .transitionTo(SagaState.CLEARING_SUBMITTED)
                .transitionTo(SagaState.COMPENSATING)
                .transitionTo(SagaState.COMPENSATED);

        assertTrue(state.isTerminal());
        DomainException ex = assertThrows(DomainException.class, () -> state.transitionTo(SagaState.SETTLED));
        assertEquals(ErrorCode.ILLEGAL_SAGA_TRANSITION, ex.getErrorCode());
    }

    @Test
    void serviceAuthTokenVerifiesValidAndRejectsTamperedOrExpired() {
        Instant now = Instant.now();
        String token = ServiceAuthTokenUtil.issueToken("orchestrator-service", SECRET, now);

        Optional<String> verified = ServiceAuthTokenUtil.verifyToken(token, SECRET, now.plusSeconds(30));
        assertTrue(verified.isPresent());
        assertEquals("orchestrator-service", verified.get());

        // Expired token outside 300s clock skew
        assertTrue(ServiceAuthTokenUtil.verifyToken(token, SECRET, now.plusSeconds(600)).isEmpty());

        // Tampered signature
        String tampered = token.substring(0, token.length() - 4) + "AAAA";
        assertTrue(ServiceAuthTokenUtil.verifyToken(tampered, SECRET, now).isEmpty());
    }

    @Test
    void piiMaskingRedactsSensitiveValues() {
        assertEquals("a***@settlegrid.dev", PiiMaskingUtil.maskEmail("alice@settlegrid.dev"));
        assertEquals("192.168.x.x", PiiMaskingUtil.maskIp("192.168.42.99"));
        assertEquals("****9012", PiiMaskingUtil.maskAccountNumber("SG-ALPHA-9012"));
        String redacted = PiiMaskingUtil.redactFreeText("User bob@corp.io failed from 10.20.30.40");
        assertFalse(redacted.contains("bob@corp.io"));
        assertFalse(redacted.contains("10.20.30.40"));
    }

    @Test
    void iso20022Pacs008EscapesXmlSpecialCharacters() {
        Iso20022Pacs008 msg = new Iso20022Pacs008(
                "MSG<1>&2",
                UUID.randomUUID(),
                "ALPHABIC",
                "ACCT-1",
                "BETABIC",
                "ACCT-2",
                new BigDecimal("125.5000"),
                CurrencyCode.USD,
                "RTGS_INSTANT",
                Instant.now()
        );
        String xml = msg.toCanonicalXml();
        assertTrue(xml.contains("MSG&lt;1&gt;&amp;2"));
        assertTrue(xml.contains("Ccy=\"USD\""));
    }
}
