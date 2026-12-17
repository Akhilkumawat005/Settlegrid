package com.settlegrid.orchestrator.bootstrap;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.orchestrator.domain.UserEntity;
import com.settlegrid.orchestrator.repository.UserRepository;
import com.settlegrid.orchestrator.saga.DownstreamClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Seeds local multi-institution personas and funded accounts when BOOTSTRAP_DEMO_ENABLED=true.
 */
@Component
public class DemoDataBootstrap {
    private static final Logger log = LoggerFactory.getLogger(DemoDataBootstrap.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DownstreamClients downstreamClients;
    private final boolean enabled;

    public DemoDataBootstrap(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            DownstreamClients downstreamClients,
            @Value("${settlegrid.bootstrap.demo-enabled:false}") boolean enabled
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.downstreamClients = downstreamClients;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seedDemoEnvironment() {
        if (!enabled) {
            return;
        }
        List<DemoPersona> personas = List.of(
                new DemoPersona("admin@settlegrid.dev", "Admin@SettleGrid2026!", "Platform Admin",
                        Role.ADMIN, "INST_ALPHA", "SG-ALPHA-001", "25000.0000"),
                new DemoPersona("operator@settlegrid.dev", "Operator@SettleGrid2026!", "Clearing Operator",
                        Role.OPERATOR, "INST_BETA", "SG-BETA-001", "25000.0000"),
                new DemoPersona("auditor@settlegrid.dev", "Auditor@SettleGrid2026!", "Compliance Auditor",
                        Role.AUDITOR, "INST_GAMMA", "SG-GAMMA-001", "25000.0000"),
                new DemoPersona("merchant@settlegrid.dev", "Merchant@SettleGrid2026!", "Nexus Merchant",
                        Role.MERCHANT, "INST_DELTA", "SG-DELTA-001", "15000.0000"),
                new DemoPersona("alice@settlegrid.dev", "Customer@SettleGrid2026!", "Alice Treasury",
                        Role.CUSTOMER, "INST_ALPHA", "SG-ALICE-001", "10000.0000")
        );

        for (DemoPersona p : personas) {
            UserEntity user = userRepository.findByEmailIgnoreCase(p.email()).orElseGet(() -> {
                UUID uid = UUID.nameUUIDFromBytes(("user:" + p.email()).getBytes(StandardCharsets.UTF_8));
                return userRepository.save(new UserEntity(
                        uid,
                        p.email(),
                        passwordEncoder.encode(p.password()),
                        p.fullName(),
                        p.role(),
                        p.institutionCode(),
                        Instant.now()
                ));
            });

            provisionAndFundWithRetry(user.getId(), p);
        }
    }

    private void provisionAndFundWithRetry(UUID userId, DemoPersona p) {
        UUID accountId = UUID.nameUUIDFromBytes(("acct:" + p.accountNumber()).getBytes(StandardCharsets.UTF_8));
        String ledgerType = p.role() == Role.MERCHANT ? "MERCHANT" : "CUSTOMER";

        for (int attempt = 1; attempt <= 12; attempt++) {
            try {
                downstreamClients.provisionAccount(
                        accountId, p.accountNumber(), userId, p.institutionCode(), ledgerType, CurrencyCode.USD);
                downstreamClients.fundAccount(
                        "DEMO-FUND-" + p.accountNumber(),
                        accountId,
                        new BigDecimal(p.initialBalance()),
                        CurrencyCode.USD,
                        "demo-bootstrap"
                );
                return;
            } catch (Exception ex) {
                if (attempt == 12) {
                    log.warn("Could not seed ledger demo account {}: {}", p.accountNumber(), ex.getMessage());
                    return;
                }
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private record DemoPersona(
            String email,
            String password,
            String fullName,
            Role role,
            String institutionCode,
            String accountNumber,
            String initialBalance
    ) {
    }
}
