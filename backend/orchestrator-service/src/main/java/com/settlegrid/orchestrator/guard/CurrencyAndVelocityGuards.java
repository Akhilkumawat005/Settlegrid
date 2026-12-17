package com.settlegrid.orchestrator.guard;

import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.orchestrator.security.RedisSecurityService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

@Component
public class CurrencyAndVelocityGuards {

    @Component
    public static class CurrencyConsistencyGuard implements PaymentGuard {
        @Override
        public int order() {
            return 30;
        }

        @Override
        public void validate(PaymentGuardContext ctx) {
            if (ctx.sourceAccount().currency() != ctx.currency()
                    || ctx.targetAccount().currency() != ctx.currency()) {
                throw new DomainException(
                        ErrorCode.CURRENCY_MISMATCH,
                        "Source, target, and transfer currencies must match (" + ctx.currency() + ")"
                );
            }
        }
    }

    @Component
    public static class VelocityQuotaGuard implements PaymentGuard {
        private final RedisSecurityService redisSecurityService;
        private final BigDecimal dailyLimit;

        public VelocityQuotaGuard(
                RedisSecurityService redisSecurityService,
                @Value("${settlegrid.risk.daily-velocity-limit:50000.0000}") BigDecimal dailyLimit
        ) {
            this.redisSecurityService = redisSecurityService;
            this.dailyLimit = dailyLimit;
        }

        @Override
        public int order() {
            return 40;
        }

        @Override
        public void validate(PaymentGuardContext ctx) {
            redisSecurityService.checkAndRecordDailyVelocity(ctx.sourceAccountId(), ctx.amount(), dailyLimit);
        }
    }

    @Component
    public static class PaymentGuardChain {
        private final List<PaymentGuard> orderedGuards;

        public PaymentGuardChain(List<PaymentGuard> guards) {
            this.orderedGuards = guards.stream()
                    .sorted(Comparator.comparingInt(PaymentGuard::order))
                    .toList();
        }

        public void execute(PaymentGuardContext context) {
            for (PaymentGuard guard : orderedGuards) {
                guard.validate(context);
            }
        }
    }
}
