package com.businessplatform.webhook.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** What a webhook address may be, which events it may ask for, how deliveries are signed and when they are retried. */
public final class WebhookRules {

    public static final int MAX_ENDPOINTS = 5;
    public static final Set<String> EVENT_TYPES = Set.of("sale.completed", "sale.voided", "return.recorded", "cash.closed", "stock.low");
    public static final List<Duration> RETRIES = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6), Duration.ofHours(12));

    private WebhookRules() {
    }

    /** A public https address on the standard port, with no credentials or fragment: the shape checks that need no network. */
    public static URI validatedUrl(String text) {
        var raw = text == null ? "" : text.strip();
        URI uri;
        try {
            uri = new URI(raw);
        } catch (URISyntaxException exception) {
            throw invalid("Escribe una dirección completa, que empiece con https://");
        }
        if (raw.length() > 500 || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            throw invalid("La dirección debe empezar con https:// y tener un nombre de sitio.");
        }
        if (uri.getRawUserInfo() != null || uri.getRawFragment() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
            throw invalid("La dirección no puede llevar usuario, clave, puerto distinto de 443 ni #.");
        }
        var host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) {
            throw invalid("La dirección debe ser pública en internet.");
        }
        // An address written as numbers is judged now; names are resolved and judged again before each send.
        if (host.matches("[0-9.]+") || host.startsWith("[")) {
            try {
                if (!isPublic(InetAddress.getByName(host.replace("[", "").replace("]", "")))) {
                    throw invalid("La dirección debe ser pública en internet.");
                }
            } catch (java.net.UnknownHostException exception) {
                throw invalid("La dirección no es válida.");
            }
        }
        return uri;
    }

    public static List<String> validatedEvents(List<String> types) {
        var clean = new LinkedHashSet<String>();
        for (var type : types == null ? List.<String>of() : types) {
            if (!EVENT_TYPES.contains(type)) {
                throw invalid("Ese evento no existe.");
            }
            clean.add(type);
        }
        if (clean.isEmpty()) {
            throw invalid("Elige al menos un evento.");
        }
        return List.copyOf(clean);
    }

    /**
     * Whether a resolved address is safe to call: never loopback, private, link-local, multicast, unspecified, shared
     * carrier space (100.64.0.0/10) or IPv6 unique-local, so a webhook can never reach the platform's own network.
     */
    public static boolean isPublic(InetAddress address) {
        if (address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        var bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            var first = bytes[0] & 0xff;
            var second = bytes[1] & 0xff;
            return !(first == 0 || first >= 240 || (first == 100 && second >= 64 && second <= 127) || (first == 192 && second == 0 && (bytes[2] & 0xff) == 0)
                    || (first == 198 && (second == 18 || second == 19)));
        }
        if (address instanceof Inet6Address) {
            // fc00::/7 unique-local, and IPv4-mapped addresses are judged by their IPv4 part.
            if ((bytes[0] & 0xfe) == 0xfc) {
                return false;
            }
            var mapped = true;
            for (var index = 0; index < 10; index++) {
                mapped &= bytes[index] == 0;
            }
            if (mapped && (bytes[10] & 0xff) == 0xff && (bytes[11] & 0xff) == 0xff) {
                try {
                    return isPublic(InetAddress.getByAddress(new byte[] {bytes[12], bytes[13], bytes[14], bytes[15]}));
                } catch (java.net.UnknownHostException impossible) {
                    return false;
                }
            }
        }
        return true;
    }

    /** "t=<seconds>,v1=<hex>", the HMAC-SHA256 of "seconds.body" with the endpoint's secret. */
    public static String signature(String secret, long epochSeconds, String body) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            var digest = mac.doFinal((epochSeconds + "." + body).getBytes(StandardCharsets.UTF_8));
            return "t=" + epochSeconds + ",v1=" + HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is not available", exception);
        }
    }

    /** When to try again after this many failed attempts, or null to give up. */
    public static Duration retryAfter(int attempts) {
        return attempts >= 1 && attempts <= RETRIES.size() ? RETRIES.get(attempts - 1) : null;
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_WEBHOOK", message);
    }
}
