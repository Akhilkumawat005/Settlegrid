package com.settlegrid.orchestrator.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class OrchestratorRateLimitFilter extends OncePerRequestFilter {
    private final RedisSecurityService redisSecurityService;
    private final int authLimitPerMin;
    private final int paymentLimitPerMin;

    public OrchestratorRateLimitFilter(
            RedisSecurityService redisSecurityService,
            @Value("${settlegrid.rate-limit.auth-per-minute:30}") int authLimitPerMin,
            @Value("${settlegrid.rate-limit.payment-per-minute:120}") int paymentLimitPerMin
    ) {
        this.redisSecurityService = redisSecurityService;
        this.authLimitPerMin = authLimitPerMin;
        this.paymentLimitPerMin = paymentLimitPerMin;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String uri = request.getRequestURI();
        String clientIp = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";

        if (uri.startsWith("/api/v1/auth/") && "POST".equalsIgnoreCase(request.getMethod())) {
            if (!redisSecurityService.allowRequest("rl:auth:" + clientIp, authLimitPerMin)) {
                rejectTooMany(response);
                return;
            }
        } else if (uri.equals("/api/v1/payments") && "POST".equalsIgnoreCase(request.getMethod())) {
            if (!redisSecurityService.allowRequest("rl:pay:" + clientIp, paymentLimitPerMin)) {
                rejectTooMany(response);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private static void rejectTooMany(HttpServletResponse response) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", "60");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("""
                {"type":"https://settlegrid.dev/errors/security/rate-limit-exceeded",
                 "title":"RATE_LIMIT_EXCEEDED","status":429,
                 "detail":"Rate limit exceeded. Retry after 60 seconds."}
                """);
    }
}
