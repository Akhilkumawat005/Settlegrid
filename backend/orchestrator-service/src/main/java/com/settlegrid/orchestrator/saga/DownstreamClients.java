package com.settlegrid.orchestrator.saga;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.dto.ClearingDtos.ClearingSubmissionResponse;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.dto.LedgerDtos.CompensateReservationRequest;
import com.settlegrid.contracts.dto.LedgerDtos.FinalizeSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsResponse;
import com.settlegrid.contracts.dto.LedgerDtos.SettlementJournalResponse;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.security.ServiceAuthTokenUtil;
import com.settlegrid.contracts.security.SettleGridAuthFilter;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Authenticated internal HTTP client bridging orchestrator-service, ledger-service,
 * and clearing-netting-service with correlation propagation and HMAC service tokens.
 */
@Component
public class DownstreamClients {
    private final RestClient restClient;
    private final String ledgerBaseUrl;
    private final String clearingBaseUrl;
    private final String internalServiceSecret;

    public DownstreamClients(
            @Value("${settlegrid.clients.ledger-base-url}") String ledgerBaseUrl,
            @Value("${settlegrid.clients.clearing-base-url}") String clearingBaseUrl,
            @Value("${settlegrid.security.internal-service-secret}") String internalServiceSecret
    ) {
        this.restClient = RestClient.builder().build();
        this.ledgerBaseUrl = ledgerBaseUrl;
        this.clearingBaseUrl = clearingBaseUrl;
        this.internalServiceSecret = internalServiceSecret;
    }

    public AccountSnapshot fetchAccount(UUID accountId) {
        try {
            return restClient.get()
                    .uri(ledgerBaseUrl + "/internal/ledger/accounts/" + accountId)
                    .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                    .header(SettleGridAuthFilter.CORRELATION_HEADER, corrId())
                    .retrieve()
                    .body(AccountSnapshot.class);
        } catch (HttpClientErrorException.NotFound ex) {
            throw new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found: " + accountId);
        } catch (Exception ex) {
            throw new DomainException(ErrorCode.DOWNSTREAM_UNAVAILABLE, "Ledger service unavailable", ex);
        }
    }

    public AccountSnapshot provisionAccount(
            UUID accountId,
            String accountNumber,
            UUID ownerUserId,
            String institutionCode,
            String accountType,
            CurrencyCode currency
    ) {
        return restClient.post()
                .uri(ledgerBaseUrl + "/internal/ledger/accounts")
                .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ProvisionAccountPayload(
                        accountId, accountNumber, ownerUserId, institutionCode, accountType, currency))
                .retrieve()
                .body(AccountSnapshot.class);
    }

    public void fundAccount(
            String idempotencyKey,
            UUID targetAccountId,
            BigDecimal amount,
            CurrencyCode currency,
            String actorMasked
    ) {
        restClient.post()
                .uri(ledgerBaseUrl + "/internal/ledger/fund")
                .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(new FundAccountPayload(
                        idempotencyKey, corrId(), targetAccountId, amount, currency, actorMasked))
                .retrieve()
                .toBodilessEntity();
    }

    public ReserveFundsResponse reserveFunds(ReserveFundsRequest req) {
        try {
            return restClient.post()
                    .uri(ledgerBaseUrl + "/internal/ledger/reserve")
                    .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                    .header(SettleGridAuthFilter.CORRELATION_HEADER, corrId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(req)
                    .retrieve()
                    .body(ReserveFundsResponse.class);
        } catch (HttpClientErrorException.UnprocessableEntity ex) {
            throw new DomainException(ErrorCode.INSUFFICIENT_FUNDS, "Insufficient available balance for reservation");
        } catch (HttpClientErrorException ex) {
            String msg = ex.getResponseBodyAsString();
            throw new DomainException(ErrorCode.INVALID_REQUEST,
                    (msg == null || msg.isBlank()) ? ex.getMessage() : msg);
        } catch (Exception ex) {
            throw new DomainException(ErrorCode.DOWNSTREAM_UNAVAILABLE, "Ledger reservation failed", ex);
        }
    }

    public SettlementJournalResponse finalizeSettlement(FinalizeSettlementRequest req) {
        return restClient.post()
                .uri(ledgerBaseUrl + "/internal/ledger/finalize")
                .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                .header(SettleGridAuthFilter.CORRELATION_HEADER, corrId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .retrieve()
                .body(SettlementJournalResponse.class);
    }

    public SettlementJournalResponse compensateReservation(CompensateReservationRequest req) {
        return restClient.post()
                .uri(ledgerBaseUrl + "/internal/ledger/compensate")
                .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                .header(SettleGridAuthFilter.CORRELATION_HEADER, corrId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .retrieve()
                .body(SettlementJournalResponse.class);
    }

    public ClearingSubmissionResponse submitClearing(SubmitClearingRequest req) {
        return restClient.post()
                .uri(clearingBaseUrl + "/internal/clearing/submit")
                .header(ServiceAuthTokenUtil.SERVICE_AUTH_HEADER, issueToken())
                .header(SettleGridAuthFilter.CORRELATION_HEADER, corrId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .retrieve()
                .body(ClearingSubmissionResponse.class);
    }

    private String issueToken() {
        return ServiceAuthTokenUtil.issueToken("orchestrator-service", internalServiceSecret, Instant.now());
    }

    private static String corrId() {
        String id = MDC.get("correlationId");
        return (id == null || id.isBlank()) ? UUID.randomUUID().toString() : id;
    }

    private record ProvisionAccountPayload(
            UUID accountId,
            String accountNumber,
            UUID ownerUserId,
            String institutionCode,
            String accountType,
            CurrencyCode currency
    ) {
    }

    private record FundAccountPayload(
            String idempotencyKey,
            String correlationId,
            UUID targetAccountId,
            BigDecimal amount,
            CurrencyCode currency,
            String actorMasked
    ) {
    }
}
