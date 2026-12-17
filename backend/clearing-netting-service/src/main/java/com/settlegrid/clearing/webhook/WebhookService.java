package com.settlegrid.clearing.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.settlegrid.clearing.domain.WebhookDeliveryEntity;
import com.settlegrid.clearing.domain.WebhookEndpointEntity;
import com.settlegrid.clearing.repository.WebhookDeliveryRepository;
import com.settlegrid.clearing.repository.WebhookEndpointRepository;
import com.settlegrid.clearing.webhook.AesGcmCryptoUtil.EncryptedSecret;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WebhookService {
    private static final HexFormat HEX = HexFormat.of();

    private final WebhookEndpointRepository endpointRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final ObjectMapper objectMapper;
    private final String encryptionKey;
    private final boolean allowPrivateTargets;
    private final HttpClient httpClient;

    public WebhookService(
            WebhookEndpointRepository endpointRepository,
            WebhookDeliveryRepository deliveryRepository,
            ObjectMapper objectMapper,
            @Value("${settlegrid.webhooks.encryption-key}") String encryptionKey,
            @Value("${settlegrid.webhooks.allow-private-targets-for-test:false}") boolean allowPrivateTargets
    ) {
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
        this.objectMapper = objectMapper;
        this.encryptionKey = encryptionKey;
        this.allowPrivateTargets = allowPrivateTargets;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Transactional
    public WebhookEndpointView registerEndpoint(UUID ownerUserId, String targetUrl, String signingSecret) {
        URI validated = SsrfUrlValidator.validate(targetUrl, allowPrivateTargets);
        EncryptedSecret encrypted = AesGcmCryptoUtil.encrypt(signingSecret, encryptionKey);
        WebhookEndpointEntity entity = new WebhookEndpointEntity(
                UUID.randomUUID(),
                ownerUserId,
                validated.toString(),
                encrypted.ciphertextB64(),
                encrypted.ivB64(),
                true,
                Instant.now()
        );
        WebhookEndpointEntity saved = endpointRepository.save(entity);
        return new WebhookEndpointView(saved.getId(), saved.getTargetUrl(), saved.isActive(), saved.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<WebhookEndpointView> listEndpoints(UUID ownerUserId, Role role) {
        List<WebhookEndpointEntity> list = (role == Role.ADMIN || role == Role.OPERATOR || role == Role.AUDITOR)
                ? endpointRepository.findAll()
                : endpointRepository.findByOwnerUserIdOrderByCreatedAtDesc(ownerUserId);
        return list.stream()
                .map(e -> new WebhookEndpointView(e.getId(), e.getTargetUrl(), e.isActive(), e.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WebhookDeliveryEntity> recentDeliveries(UUID ownerUserId, Role role) {
        if (role == Role.ADMIN || role == Role.OPERATOR || role == Role.AUDITOR) {
            return deliveryRepository.findTop50ByOrderByCreatedAtDesc();
        }
        List<UUID> ownedEndpointIds = endpointRepository.findByOwnerUserIdOrderByCreatedAtDesc(ownerUserId)
                .stream()
                .map(WebhookEndpointEntity::getId)
                .toList();
        if (ownedEndpointIds.isEmpty()) {
            return List.of();
        }
        return deliveryRepository.findTop50ByEndpointIdInOrderByCreatedAtDesc(ownedEndpointIds);
    }

    @Transactional
    public void dispatchEvent(String eventType, String correlationId, Map<String, Object> data) {
        List<WebhookEndpointEntity> activeEndpoints = endpointRepository.findByActiveTrue();
        if (activeEndpoints.isEmpty()) {
            return;
        }
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(Map.of(
                    "eventType", eventType,
                    "correlationId", correlationId,
                    "timestamp", Instant.now().toString(),
                    "data", data
            ));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Webhook JSON serialization failed", ex);
        }

        for (WebhookEndpointEntity endpoint : activeEndpoints) {
            String secret = AesGcmCryptoUtil.decrypt(
                    endpoint.getSecretCiphertext(), endpoint.getSecretIv(), encryptionKey);
            String timestamp = String.valueOf(Instant.now().getEpochSecond());
            String sig = hmacHex(timestamp + "." + payloadJson, secret);
            String sigHeader = "t=" + timestamp + ",v1=" + sig;

            Integer httpStatus = null;
            String deliveryStatus;
            String errorMsg = null;

            try {
                URI uri = SsrfUrlValidator.validate(endpoint.getTargetUrl(), allowPrivateTargets);
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(4))
                        .header("Content-Type", "application/json")
                        .header("X-SettleGrid-Signature", sigHeader)
                        .header("X-Correlation-Id", correlationId)
                        .POST(HttpRequest.BodyPublishers.ofString(payloadJson))
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                httpStatus = response.statusCode();
                deliveryStatus = (httpStatus >= 200 && httpStatus < 300) ? "DELIVERED" : "FAILED";
            } catch (DomainException ex) {
                deliveryStatus = "BLOCKED_SSRF";
                errorMsg = ex.getMessage();
            } catch (Exception ex) {
                deliveryStatus = "FAILED";
                errorMsg = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            }

            deliveryRepository.save(new WebhookDeliveryEntity(
                    UUID.randomUUID(),
                    endpoint.getId(),
                    eventType,
                    correlationId,
                    payloadJson,
                    sigHeader,
                    httpStatus,
                    deliveryStatus,
                    errorMsg != null && errorMsg.length() > 250 ? errorMsg.substring(0, 250) : errorMsg,
                    Instant.now()
            ));
        }
    }

    @Transactional
    public void deactivateEndpoint(UUID endpointId, UUID callerUserId, Role role) {
        WebhookEndpointEntity endpoint = endpointRepository.findById(endpointId)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Webhook endpoint not found"));
        if (role != Role.ADMIN && !callerUserId.equals(endpoint.getOwnerUserId())) {
            throw new DomainException(ErrorCode.FORBIDDEN_RESOURCE, "Cannot deactivate another user's webhook");
        }
        endpoint.setActive(false);
        endpointRepository.save(endpoint);
    }

    private static String hmacHex(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HEX.formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC calculation failed", ex);
        }
    }

    public record WebhookEndpointView(UUID id, String targetUrl, boolean active, Instant createdAt) {
    }
}
