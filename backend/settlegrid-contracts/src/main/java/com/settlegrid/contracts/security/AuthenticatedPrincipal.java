package com.settlegrid.contracts.security;

import com.settlegrid.contracts.domain.Role;

import java.util.UUID;

/**
 * Authenticated edge caller principal shared across SettleGrid microservices.
 */
public record AuthenticatedPrincipal(UUID userId, String email, Role role, String institutionCode) {
}
