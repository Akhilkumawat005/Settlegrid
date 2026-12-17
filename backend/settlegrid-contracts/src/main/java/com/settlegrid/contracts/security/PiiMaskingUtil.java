package com.settlegrid.contracts.security;

import java.util.regex.Pattern;

/**
 * Privacy minimization utilities that redact emails, IPs, and account numbers before logging or external triage.
 */
public final class PiiMaskingUtil {
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("([a-zA-Z0-9._%+-])([a-zA-Z0-9._%+-]*)(@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})");
    private static final Pattern IPV4_PATTERN =
            Pattern.compile("\\b(\\d{1,3})\\.(\\d{1,3})\\.\\d{1,3}\\.(\\d{1,3})\\b");

    private PiiMaskingUtil() {
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }
        int atIndex = email.indexOf('@');
        if (atIndex <= 1) {
            return "***" + (atIndex >= 0 ? email.substring(atIndex) : "");
        }
        return email.charAt(0) + "***" + email.substring(atIndex);
    }

    public static String maskIp(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return "unknown";
        }
        String[] parts = ipAddress.split("\\.");
        if (parts.length == 4) {
            return parts[0] + "." + parts[1] + ".x.x";
        }
        int colonIdx = ipAddress.indexOf(':');
        if (colonIdx > 0) {
            return ipAddress.substring(0, Math.min(colonIdx + 4, ipAddress.length())) + "::masked";
        }
        return "masked-ip";
    }

    public static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    public static String redactFreeText(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String maskedEmails = EMAIL_PATTERN.matcher(text).replaceAll("$1***$3");
        return IPV4_PATTERN.matcher(maskedEmails).replaceAll("$1.$2.x.x");
    }
}
