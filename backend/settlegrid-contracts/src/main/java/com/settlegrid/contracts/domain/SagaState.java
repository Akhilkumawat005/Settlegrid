package com.settlegrid.contracts.domain;

import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;

import java.util.EnumSet;
import java.util.Set;

/**
 * State Pattern implementation governing legal Saga lifecycle transitions.
 */
public enum SagaState {
    INITIATED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.of(GUARDS_PASSED, FAILED);
        }
    },
    GUARDS_PASSED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.of(FUNDS_RESERVED, FAILED);
        }
    },
    FUNDS_RESERVED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.of(CLEARING_SUBMITTED, BATCH_QUEUED, COMPENSATING, SETTLED);
        }
    },
    CLEARING_SUBMITTED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.of(SETTLED, COMPENSATING, BATCH_QUEUED);
        }
    },
    BATCH_QUEUED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.of(SETTLED, COMPENSATING);
        }
    },
    COMPENSATING {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.of(COMPENSATED, FAILED);
        }
    },
    SETTLED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.noneOf(SagaState.class);
        }
    },
    COMPENSATED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.noneOf(SagaState.class);
        }
    },
    FAILED {
        @Override
        public Set<SagaState> allowedTransitions() {
            return EnumSet.noneOf(SagaState.class);
        }
    };

    public abstract Set<SagaState> allowedTransitions();

    public boolean isTerminal() {
        return allowedTransitions().isEmpty();
    }

    public boolean canTransitionTo(SagaState target) {
        return target != null && allowedTransitions().contains(target);
    }

    public SagaState transitionTo(SagaState target) {
        if (!canTransitionTo(target)) {
            throw new DomainException(
                    ErrorCode.ILLEGAL_SAGA_TRANSITION,
                    "Cannot transition payment saga from " + this + " to " + target
            );
        }
        return target;
    }
}
