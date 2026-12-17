package com.settlegrid.orchestrator.web;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import com.settlegrid.contracts.security.JwtClaimsCodec;
import com.settlegrid.orchestrator.saga.DownstreamClients;
import com.settlegrid.orchestrator.security.AuthService;
import com.settlegrid.orchestrator.security.AuthService.AuthSession;
import com.settlegrid.orchestrator.security.AuthService.UserProfile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final String REFRESH_COOKIE = "sg_refresh_token";

    private final AuthService authService;
    private final DownstreamClients downstreamClients;
    private final JwtClaimsCodec jwtCodec;
    private final boolean cookieSecure;

    public AuthController(
            AuthService authService,
            DownstreamClients downstreamClients,
            JwtClaimsCodec jwtCodec,
            @Value("${settlegrid.security.cookie-secure:false}") boolean cookieSecure
    ) {
        this.authService = authService;
        this.downstreamClients = downstreamClients;
        this.jwtCodec = jwtCodec;
        this.cookieSecure = cookieSecure;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserProfile register(@Valid @RequestBody RegisterRequest req) {
        UserProfile profile = authService.registerPublicUser(
                req.email(), req.password(), req.fullName(), req.role());
        String acctNum = "SG-" + profile.role().name().substring(0, 3) + "-"
                + profile.id().toString().substring(0, 6).toUpperCase();
        downstreamClients.provisionAccount(
                UUID.randomUUID(),
                acctNum,
                profile.id(),
                profile.institutionCode(),
                profile.role().name(),
                CurrencyCode.USD
        );
        return profile;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthTokenResponse> login(@Valid @RequestBody LoginRequest req) {
        AuthSession session = authService.login(req.email(), req.password());
        return respondWithSession(session);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthTokenResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken
    ) {
        AuthSession session = authService.rotateRefreshToken(refreshToken);
        return respondWithSession(session);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<Void> logout(
            HttpServletRequest request,
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken
    ) {
        String header = request.getHeader("Authorization");
        String jti = null;
        java.time.Instant exp = null;
        if (header != null && header.startsWith("Bearer ")) {
            var parsed = jwtCodec.parseAndVerify(header.substring(7));
            if (parsed.isPresent()) {
                jti = parsed.get().jti();
                exp = parsed.get().expiresAt();
            }
        }
        authService.logout(jti, exp, refreshToken);
        ResponseCookie cleared = ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cleared.toString()).build();
    }

    @GetMapping("/me")
    public AuthenticatedPrincipal me(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return principal;
    }

    private ResponseEntity<AuthTokenResponse> respondWithSession(AuthSession session) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, session.refreshToken())
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(Duration.ofDays(7))
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new AuthTokenResponse(session.accessToken(), session.expiresInSeconds(), session.user()));
    }

    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 10, max = 100) String password,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            Role role
    ) {
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record AuthTokenResponse(String accessToken, long expiresInSeconds, UserProfile user) {
    }
}
