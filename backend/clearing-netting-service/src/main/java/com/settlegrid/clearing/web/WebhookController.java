package com.settlegrid.clearing.web;

import com.settlegrid.clearing.domain.WebhookDeliveryEntity;
import com.settlegrid.clearing.webhook.WebhookService;
import com.settlegrid.clearing.webhook.WebhookService.WebhookEndpointView;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {
    private final WebhookService webhookService;

    public WebhookController(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @GetMapping
    public List<WebhookEndpointView> list(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return webhookService.listEndpoints(principal.userId(), principal.role());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookEndpointView register(
            @Valid @RequestBody RegisterWebhookRequest req,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return webhookService.registerEndpoint(principal.userId(), req.targetUrl(), req.signingSecret());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        webhookService.deactivateEndpoint(id, principal.userId(), principal.role());
    }

    @GetMapping("/deliveries")
    public List<WebhookDeliveryEntity> deliveries(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return webhookService.recentDeliveries(principal.userId(), principal.role());
    }

    @PostMapping("/test-dispatch")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void testDispatch(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        webhookService.dispatchEvent("TEST_PING", "TEST-" + UUID.randomUUID().toString().substring(0, 8),
                Map.of("triggeredBy", principal.role().name()));
    }

    public record RegisterWebhookRequest(
            @NotBlank @Size(max = 512) String targetUrl,
            @NotBlank @Size(min = 16, max = 128) String signingSecret
    ) {
    }
}
