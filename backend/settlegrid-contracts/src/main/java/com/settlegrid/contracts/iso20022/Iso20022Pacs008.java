package com.settlegrid.contracts.iso20022;

import com.settlegrid.contracts.domain.CurrencyCode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Canonical ISO 20022 pacs.008 Financial Institution Credit Transfer payload model.
 */
public record Iso20022Pacs008(
        @NotBlank String msgId,
        @NotNull UUID endToEndSagaId,
        @NotBlank String debtorAgentBic,
        @NotBlank String debtorAccount,
        @NotBlank String creditorAgentBic,
        @NotBlank String creditorAccount,
        @NotNull @DecimalMin("0.0001") BigDecimal interbankSettlementAmount,
        @NotNull CurrencyCode currency,
        @NotBlank String settlementMethod,
        @NotNull Instant creationDateTime
) {
    public String toCanonicalXml() {
        return "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.10\">"
                + "<FIToFICstmrCdtTrf>"
                + "<GrpHdr><MsgId>" + escapeXml(msgId) + "</MsgId>"
                + "<CreDtTm>" + creationDateTime + "</CreDtTm><NbOfTxs>1</NbOfTxs></GrpHdr>"
                + "<CdtTrfTxInf>"
                + "<PmtId><EndToEndId>" + endToEndSagaId + "</EndToEndId></PmtId>"
                + "<IntrBkSttlmAmt Ccy=\"" + currency.name() + "\">"
                + interbankSettlementAmount.toPlainString() + "</IntrBkSttlmAmt>"
                + "<DbtrAgt><FinInstnId><BICFI>" + escapeXml(debtorAgentBic) + "</BICFI></FinInstnId></DbtrAgt>"
                + "<DbtrAcct><Id><Othr><Id>" + escapeXml(debtorAccount) + "</Id></Othr></Id></DbtrAcct>"
                + "<CdtrAgt><FinInstnId><BICFI>" + escapeXml(creditorAgentBic) + "</BICFI></FinInstnId></CdtrAgt>"
                + "<CdtrAcct><Id><Othr><Id>" + escapeXml(creditorAccount) + "</Id></Othr></Id></CdtrAcct>"
                + "<SttlmInf><SttlmMtd>" + escapeXml(settlementMethod) + "</SttlmMtd></SttlmInf>"
                + "</CdtTrfTxInf></FIToFICstmrCdtTrf></Document>";
    }

    private static String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
