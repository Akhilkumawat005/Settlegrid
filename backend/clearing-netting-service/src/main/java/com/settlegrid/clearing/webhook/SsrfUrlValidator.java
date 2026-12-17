package com.settlegrid.clearing.webhook;

import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * Validates outbound webhook URLs against SSRF (loopback, RFC1918, link-local, CGNAT, IPv6 ULA).
 */
public final class SsrfUrlValidator {
    private SsrfUrlValidator() {
    }

    public static URI validate(String rawUrl, boolean allowPrivateForTest) {
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new DomainException(ErrorCode.SSRF_TARGET_BLOCKED, "Malformed webhook URL");
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            throw new DomainException(ErrorCode.SSRF_TARGET_BLOCKED, "Webhook scheme must be http or https");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new DomainException(ErrorCode.SSRF_TARGET_BLOCKED, "Webhook URL missing host");
        }
        if ("localhost".equalsIgnoreCase(host) && !allowPrivateForTest) {
            throw new DomainException(ErrorCode.SSRF_TARGET_BLOCKED, "Loopback target blocked");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (!allowPrivateForTest) {
                for (InetAddress addr : addresses) {
                    if (isBlockedAddress(addr)) {
                        throw new DomainException(
                                ErrorCode.SSRF_TARGET_BLOCKED,
                                "Blocked non-public IP target for webhook host: " + host
                        );
                    }
                }
            }
        } catch (UnknownHostException ex) {
            if (!allowPrivateForTest) {
                throw new DomainException(ErrorCode.SSRF_TARGET_BLOCKED, "Unresolvable webhook host: " + host);
            }
        }
        return uri;
    }

    public static boolean isBlockedAddress(InetAddress addr) {
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = addr.getAddress();
        if (bytes.length == 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // CGNAT 100.64.0.0/10
            if (b0 == 100 && b1 >= 64 && b1 <= 127) {
                return true;
            }
            // Benchmark/reserved ranges
            if (b0 == 0 || b0 == 169 && b1 == 254) {
                return true;
            }
        }
        if (addr instanceof Inet6Address) {
            int firstByte = bytes[0] & 0xFF;
            // Unique Local Address fc00::/7
            if ((firstByte & 0xFE) == 0xFC) {
                return true;
            }
        }
        return false;
    }
}
