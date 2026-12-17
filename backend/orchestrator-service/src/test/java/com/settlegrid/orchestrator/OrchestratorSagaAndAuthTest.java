package com.settlegrid.orchestrator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.domain.SagaState;
import com.settlegrid.contracts.dto.ClearingDtos.ClearingSubmissionResponse;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsResponse;
import com.settlegrid.contracts.dto.LedgerDtos.SettlementJournalResponse;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import com.settlegrid.contracts.security.JwtClaimsCodec;
import com.settlegrid.orchestrator.domain.IdempotencyRecordEntity;
import com.settlegrid.orchestrator.domain.OutboxEventEntity;
import com.settlegrid.orchestrator.domain.OutboxStatus;
import com.settlegrid.orchestrator.domain.PaymentSagaEntity;
import com.settlegrid.orchestrator.domain.RefreshTokenEntity;
import com.settlegrid.orchestrator.domain.UserEntity;
import com.settlegrid.orchestrator.guard.AccountEligibilityGuard;
import com.settlegrid.orchestrator.guard.ActorAuthorizationGuard;
import com.settlegrid.orchestrator.guard.CurrencyAndVelocityGuards.CurrencyConsistencyGuard;
import com.settlegrid.orchestrator.guard.CurrencyAndVelocityGuards.PaymentGuardChain;
import com.settlegrid.orchestrator.guard.CurrencyAndVelocityGuards.VelocityQuotaGuard;
import com.settlegrid.orchestrator.repository.IdempotencyRecordRepository;
import com.settlegrid.orchestrator.repository.OutboxEventRepository;
import com.settlegrid.orchestrator.repository.PaymentSagaRepository;
import com.settlegrid.orchestrator.repository.RefreshTokenRepository;
import com.settlegrid.orchestrator.repository.UserRepository;
import com.settlegrid.orchestrator.saga.DownstreamClients;
import com.settlegrid.orchestrator.saga.IdempotencyLockProvider;
import com.settlegrid.orchestrator.saga.OutboxRelayScheduler;
import com.settlegrid.orchestrator.saga.SagaDtos.InitiatePaymentRequest;
import com.settlegrid.orchestrator.saga.SagaDtos.SagaView;
import com.settlegrid.orchestrator.saga.SagaOrchestrationService;
import com.settlegrid.orchestrator.security.AuthService;
import com.settlegrid.orchestrator.security.RedisSecurityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrchestratorSagaAndAuthTest {
    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private RedisSecurityService redisSecurityService;
    @Mock
    private PaymentSagaRepository sagaRepository;
    @Mock
    private IdempotencyRecordRepository idempotencyRepository;
    @Mock
    private OutboxEventRepository outboxRepository;
    @Mock
    private IdempotencyLockProvider lockProvider;
    @Mock
    private DownstreamClients downstreamClients;

    private AuthService authService;
    private SagaOrchestrationService sagaService;
    private OutboxRelayScheduler outboxRelay;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        JwtClaimsCodec jwtCodec = new JwtClaimsCodec(
                "SettleGridUnitTestJwtSigningSecretKeyMinimum32Bytes!",
                "settlegrid-orchestrator",
                "settlegrid-api"
        );
        authService = new AuthService(
                userRepository, refreshTokenRepository, new BCryptPasswordEncoder(),
                jwtCodec, redisSecurityService, 900, 604800
        );
        PaymentGuardChain guardChain = new PaymentGuardChain(List.of(
                new ActorAuthorizationGuard(),
                new AccountEligibilityGuard(),
                new CurrencyConsistencyGuard(),
                new VelocityQuotaGuard(redisSecurityService, new BigDecimal("50000.0000"))
        ));
        sagaService = new SagaOrchestrationService(
                sagaRepository, idempotencyRepository, outboxRepository,
                lockProvider, guardChain, downstreamClients, objectMapper
        );
        outboxRelay = new OutboxRelayScheduler(outboxRepository, sagaRepository, downstreamClients, objectMapper);

        lenient().when(sagaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(outboxRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(idempotencyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void publicRegistrationRejectsPrivilegeEscalationToAdmin() {
        DomainException ex = assertThrows(DomainException.class, () ->
                authService.registerPublicUser("attacker@evil.dev", "StrongPass123!", "Attacker", Role.ADMIN));
        assertEquals(ErrorCode.PRIVILEGE_ESCALATION_DENIED, ex.getErrorCode());
    }

    @Test
    void loginLocksAccountAfterFiveFailuresAndRefreshReuseRevokesFamily() {
        BCryptPasswordEncoder enc = new BCryptPasswordEncoder();
        UserEntity user = new UserEntity(
                UUID.randomUUID(), "alice@settlegrid.dev", enc.encode("CorrectPass123!"),
                "Alice", Role.CUSTOMER, "INST_ALPHA", Instant.now());
        when(userRepository.findByEmailIgnoreCase("alice@settlegrid.dev")).thenReturn(Optional.of(user));

        for (int i = 0; i < 5; i++) {
            assertThrows(DomainException.class, () -> authService.login("alice@settlegrid.dev", "WrongPass!"));
        }
        DomainException locked = assertThrows(DomainException.class,
                () -> authService.login("alice@settlegrid.dev", "CorrectPass123!"));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, locked.getErrorCode());

        // Test refresh family revocation on reuse
        UUID familyId = UUID.randomUUID();
        RefreshTokenEntity reused = new RefreshTokenEntity(
                UUID.randomUUID(), user.getId(), familyId, "hash", Instant.now().plusSeconds(3600), Instant.now());
        reused.setRevoked(true);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(reused));

        DomainException theftEx = assertThrows(DomainException.class,
                () -> authService.rotateRefreshToken("raw-stolen-token"));
        assertEquals(ErrorCode.UNAUTHORIZED, theftEx.getErrorCode());
        verify(refreshTokenRepository).revokeFamily(familyId);
    }

    @Test
    void idempotencyGuardReplaysMatchAndRejectsPayloadTamper() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID srcId = UUID.randomUUID();
        UUID dstId = UUID.randomUUID();
        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(userId, "alice@s.dev", Role.CUSTOMER, "INST_A");

        InitiatePaymentRequest originalReq = new InitiatePaymentRequest(
                srcId, dstId, new BigDecimal("100.0000"), CurrencyCode.USD, RailType.RTGS_INSTANT, "ok");
        String hash = SagaOrchestrationService.computeRequestHash(originalReq);

        PaymentSagaEntity savedSaga = new PaymentSagaEntity(
                UUID.randomUUID(), "IDEMP-1", "CORR-1", userId, srcId, dstId,
                "SG-1", "SG-2", "INST_A", "INST_B",
                new BigDecimal("100.0000"), new BigDecimal("0.5000"),
                CurrencyCode.USD, RailType.RTGS_INSTANT, SagaState.SETTLED, Instant.now());
        SagaView cachedView = SagaView.from(savedSaga, false);

        when(idempotencyRepository.findById("IDEMP-1")).thenReturn(Optional.of(
                new IdempotencyRecordEntity("IDEMP-1", userId, hash, 201,
                        objectMapper.writeValueAsString(cachedView), Instant.now())));
        when(sagaRepository.findById(savedSaga.getId())).thenReturn(Optional.of(savedSaga));

        SagaView replayed = sagaService.initiatePayment(principal, "IDEMP-1", originalReq);
        assertTrue(replayed.idempotentReplay());
        assertEquals(savedSaga.getId(), replayed.id());

        InitiatePaymentRequest tamperedReq = new InitiatePaymentRequest(
                srcId, dstId, new BigDecimal("999.0000"), CurrencyCode.USD, RailType.RTGS_INSTANT, "tampered");
        DomainException tamperEx = assertThrows(DomainException.class,
                () -> sagaService.initiatePayment(principal, "IDEMP-1", tamperedReq));
        assertEquals(ErrorCode.IDEMPOTENCY_PAYLOAD_MISMATCH, tamperEx.getErrorCode());
        verify(downstreamClients, never()).reserveFunds(any());
    }

    @Test
    void guardChainRejectsUnauthorizedActorAndSystemAccounts() {
        UUID aliceId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        UUID srcId = UUID.randomUUID();
        UUID dstId = UUID.randomUUID();

        when(downstreamClients.fetchAccount(srcId)).thenReturn(new AccountSnapshot(
                srcId, "SG-ALICE", aliceId, "INST_A", "CUSTOMER", CurrencyCode.USD,
                new BigDecimal("500.0000"), BigDecimal.ZERO, "ACTIVE"));
        when(downstreamClients.fetchAccount(dstId)).thenReturn(new AccountSnapshot(
                dstId, "SG-MERCH", UUID.randomUUID(), "INST_B", "MERCHANT", CurrencyCode.USD,
                new BigDecimal("100.0000"), BigDecimal.ZERO, "ACTIVE"));

        AuthenticatedPrincipal attacker = new AuthenticatedPrincipal(attackerId, "evil@s.dev", Role.CUSTOMER, "INST_X");
        DomainException forbidden = assertThrows(DomainException.class, () ->
                sagaService.initiatePayment(attacker, "IDEMP-ATK",
                        new InitiatePaymentRequest(srcId, dstId, new BigDecimal("10.00"),
                                CurrencyCode.USD, RailType.RTGS_INSTANT, "steal")));
        assertEquals(ErrorCode.FORBIDDEN_RESOURCE, forbidden.getErrorCode());
    }

    @Test
    void outboxRelayCompensatesSagaAutomaticallyOnClearingRejection() throws Exception {
        UUID sagaId = UUID.randomUUID();
        UUID srcId = UUID.randomUUID();
        UUID dstId = UUID.randomUUID();
        PaymentSagaEntity saga = new PaymentSagaEntity(
                sagaId, "IDEMP-CHAOS", "CORR-CHAOS", UUID.randomUUID(), srcId, dstId,
                "SG-1", "SG-2", "INST_A", "INST_B",
                new BigDecimal("150.0000"), new BigDecimal("0.7500"),
                CurrencyCode.USD, RailType.RTGS_INSTANT, SagaState.FUNDS_RESERVED, Instant.now());
        saga.setClearingShardIndex(3);

        OutboxEventEntity event = new OutboxEventEntity(
                UUID.randomUUID(), sagaId, "SUBMIT_CLEARING",
                objectMapper.writeValueAsString(new SagaOrchestrationService.OutboxPayload(sagaId, "a***@s.dev")),
                Instant.now());

        when(sagaRepository.findById(sagaId)).thenReturn(Optional.of(saga));
        when(downstreamClients.submitClearing(any())).thenReturn(new ClearingSubmissionResponse(
                UUID.randomUUID(), sagaId, RailType.RTGS_INSTANT, ClearingStatus.REJECTED,
                "PACS008-1", "AC04", "Simulated rail rejection", false, Instant.now()));
        UUID compJournalId = UUID.randomUUID();
        when(downstreamClients.compensateReservation(any())).thenReturn(new SettlementJournalResponse(
                compJournalId, sagaId, "COMPENSATION_REVERSAL", CurrencyCode.USD,
                new BigDecimal("150.0000"), Instant.now()));

        outboxRelay.processEvent(event);

        assertEquals(SagaState.COMPENSATED, saga.getState());
        assertEquals(compJournalId, saga.getCompensationJournalId());
        assertEquals("AC04", saga.getFailureCode());
        assertEquals(OutboxStatus.COMPLETED, event.getStatus());
        verify(downstreamClients, never()).finalizeSettlement(any());
    }

    @Test
    void prodSecretGuardRejectsDevDefaultsAndAllowsRotatedSecrets() {
        var guardBadDemo = new com.settlegrid.orchestrator.security.ProdSecretGuard(
                "RotatedProdJwtSecretKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedDbPass999!",
                "RotatedRedisPass999!",
                true,
                true
        );
        assertThrows(IllegalStateException.class, guardBadDemo::validateProductionReadiness);

        var guardBadRedis = new com.settlegrid.orchestrator.security.ProdSecretGuard(
                "RotatedProdJwtSecretKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedDbPass999!",
                "SettleGridDevRedisPass2026!",
                false,
                true
        );
        assertThrows(IllegalStateException.class, guardBadRedis::validateProductionReadiness);

        var guardOk = new com.settlegrid.orchestrator.security.ProdSecretGuard(
                "RotatedProdJwtSecretKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedInternalHmacKey64CharsLongRandomHexValue1234567890abcd",
                "RotatedDbPass999!",
                "RotatedRedisPass999!",
                false,
                true
        );
        guardOk.validateProductionReadiness();
    }
}
