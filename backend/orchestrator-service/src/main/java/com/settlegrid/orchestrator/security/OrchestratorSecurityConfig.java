package com.settlegrid.orchestrator.security;

import com.settlegrid.contracts.security.JwtClaimsCodec;
import com.settlegrid.contracts.security.SettleGridAuthFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class OrchestratorSecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtClaimsCodec jwtClaimsCodec(
            @Value("${settlegrid.security.jwt-secret}") String jwtSecret,
            @Value("${settlegrid.security.jwt-issuer}") String jwtIssuer,
            @Value("${settlegrid.security.jwt-audience}") String jwtAudience
    ) {
        return new JwtClaimsCodec(jwtSecret, jwtIssuer, jwtAudience);
    }

    @Bean
    public SettleGridAuthFilter settleGridAuthFilter(
            JwtClaimsCodec jwtClaimsCodec,
            @Value("${settlegrid.security.internal-service-secret}") String internalServiceSecret,
            RedisSecurityService redisSecurityService
    ) {
        return new SettleGridAuthFilter(jwtClaimsCodec, internalServiceSecret, redisSecurityService::isJtiRevoked);
    }

    @Bean
    public SecurityFilterChain orchestratorFilterChain(
            HttpSecurity http,
            SettleGridAuthFilter authFilter,
            OrchestratorRateLimitFilter rateLimitFilter
    ) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint((req, res, ex) -> res.sendError(HttpServletResponse.SC_UNAUTHORIZED))
                        .accessDeniedHandler((req, res, ex) -> res.sendError(HttpServletResponse.SC_FORBIDDEN)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error", "/actuator/health", "/actuator/prometheus",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        .requestMatchers("/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh")
                        .permitAll()
                        .requestMatchers("/internal/**").hasRole("INTERNAL_SERVICE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/sagas/outbox/*/replay").hasAnyRole("OPERATOR", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/sagas/outbox").hasAnyRole("OPERATOR", "AUDITOR", "ADMIN")
                        .requestMatchers("/api/v1/triage/**").hasAnyRole("OPERATOR", "AUDITOR", "ADMIN")
                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().denyAll())
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(authFilter, OrchestratorRateLimitFilter.class)
                .build();
    }
}
