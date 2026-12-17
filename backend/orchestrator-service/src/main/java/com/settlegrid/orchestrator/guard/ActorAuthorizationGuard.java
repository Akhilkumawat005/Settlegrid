package com.settlegrid.orchestrator.guard;

import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import org.springframework.stereotype.Component;

@Component
public class ActorAuthorizationGuard implements PaymentGuard {
    @Override
    public int order() {
        return 10;
    }

    @Override
    public void validate(PaymentGuardContext ctx) {
        Role role = ctx.principal().role();
        if (role == Role.ADMIN || role == Role.OPERATOR) {
            return;
        }
        if (!ctx.principal().userId().equals(ctx.sourceAccount().ownerUserId())) {
            throw new DomainException(
                    ErrorCode.FORBIDDEN_RESOURCE,
                    "Actor is not authorized to debit source account " + ctx.sourceAccount().accountNumber()
            );
        }
    }
}
