package com.settlegrid.orchestrator.guard;

import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import org.springframework.stereotype.Component;

@Component
public class AccountEligibilityGuard implements PaymentGuard {
    @Override
    public int order() {
        return 20;
    }

    @Override
    public void validate(PaymentGuardContext ctx) {
        if (ctx.sourceAccountId().equals(ctx.targetAccountId())) {
            throw new DomainException(ErrorCode.INVALID_REQUEST, "Source and target accounts must differ");
        }
        if (isSystemType(ctx.sourceAccount().accountType()) || isSystemType(ctx.targetAccount().accountType())) {
            throw new DomainException(
                    ErrorCode.SYSTEM_ACCOUNT_DIRECT_TRANSFER_FORBIDDEN,
                    "Direct external transfers cannot target system treasury or shard accounts"
            );
        }
        if (!"ACTIVE".equals(ctx.sourceAccount().status()) || !"ACTIVE".equals(ctx.targetAccount().status())) {
            throw new DomainException(ErrorCode.ACCOUNT_NOT_ACTIVE, "Both source and target accounts must be ACTIVE");
        }
    }

    private static boolean isSystemType(String type) {
        return type != null && type.startsWith("SYSTEM_");
    }
}
