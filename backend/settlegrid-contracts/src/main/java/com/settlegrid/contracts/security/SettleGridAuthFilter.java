package com.settlegrid.contracts.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Shared edge JWT and internal HMAC-SHA256 service authentication filter.
 */
public class SettleGridAuthFilter extends OncePerRequestFilter {
    public static final String CORRELATION_HEADER = "X-Correlation-Id";

    private final JwtClaimsCodec jwtCodec;
    private final String internalServiceSecret;
    private final Predicate<String> revokedJtiCheck;

    public SettleGridAuthFilter(
            JwtClaimsCodec jwtCodec,
            String internalServiceSecret,
            Predicate<String> revokedJtiCheck
    ) {
        this.jwtCodec = jwtCodec;
        this.internalServiceSecret = internalServiceSecret;
        this.revokedJtiCheck = revokedJtiCheck != null ? revokedJtiCheck : jti -> false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String corrId = Optional.ofNullable(request.getHeader(CORRELATION_HEADER))
                .filter(s -> !s.isBlank())
                .orElse(UUID.randomUUID().toString());
        MDC.put("correlationId", corrId);
        response.setHeader(CORRELATION_HEADER, corrId);

        try {
            String path = request.getRequestURI();
            if (path.startsWith("/internal/")) {
                String token = request.getHeader(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER);
                ServiceAuthTokenUtil.verifyToken(token, internalServiceSecret, Instant.now())
                        .ifPresent(caller -> {
                            var auth = new UsernamePasswordAuthenticationToken(
                                    caller, null, List.of(new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE")));
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        });
            } else {
                String header = request.getHeader("Authorization");
                if (header != null && header.startsWith("Bearer ")) {
                    jwtCodec.parseAndVerify(header.substring(7))
                            .filter(parsed -> !revokedJtiCheck.test(parsed.jti()))
                            .ifPresent(parsed -> {
                                AuthenticatedPrincipal p = parsed.principal();
                                var auth = new UsernamePasswordAuthenticationToken(
                                        p,
                                        parsed.jti(),
                                        List.of(new SimpleGrantedAuthority("ROLE_" + p.role().name()))
                                );
                                SecurityContextHolder.getContext().setAuthentication(auth);
                            });
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("correlationId");
        }
    }
}
