package com.settlegrid.clearing.security;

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
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class ClearingSecurityConfig {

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
            @Value("${settlegrid.security.internal-service-secret}") String internalServiceSecret
    ) {
        return new SettleGridAuthFilter(jwtClaimsCodec, internalServiceSecret, null);
    }

    @Bean
    public SecurityFilterChain clearingFilterChain(HttpSecurity http, SettleGridAuthFilter authFilter) throws Exception {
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
                        .requestMatchers("/internal/**").hasRole("INTERNAL_SERVICE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/netting/execute").hasAnyRole("OPERATOR", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/chaos").hasAnyRole("OPERATOR", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/clearing/**").hasAnyRole("ADMIN", "OPERATOR", "AUDITOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/netting/**", "/api/v1/chaos")
                        .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/webhooks/**")
                        .hasAnyRole("MERCHANT", "AUDITOR", "OPERATOR", "ADMIN")
                        .requestMatchers("/api/v1/webhooks/**").hasAnyRole("MERCHANT", "OPERATOR", "ADMIN")
                        .anyRequest().denyAll())
                .addFilterBefore(authFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
