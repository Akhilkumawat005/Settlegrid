package com.settlegrid.contracts.domain;

/**
 * RBAC roles enforced across edge authentication and internal service authorization.
 */
public enum Role {
    CUSTOMER,
    MERCHANT,
    OPERATOR,
    AUDITOR,
    ADMIN
}
