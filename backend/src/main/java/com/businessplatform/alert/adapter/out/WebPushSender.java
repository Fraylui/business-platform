package com.businessplatform.alert.adapter.out;

import com.businessplatform.alert.application.port.PushSender;
import com.businessplatform.alert.application.port.PushStore.Subscription;
import com.businessplatform.alert.domain.WebPushCrypto;
import com.businessplatform.alert.domain.WebPushCrypto.Keys;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Posts encrypted notifications to the browser's push service, signed with the server's keys. Without configured keys
 * it makes a pair that lasts until the server restarts, enough for local work; production sets them.
 */
@Component
class WebPushSender implements PushSender {

    private static final Logger LOG = LoggerFactory.getLogger(WebPushSender.class);

    private final Keys keys;
    private final String subject;
    private final List<String> allowedHosts;
    private final List<String> insecureHosts;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    WebPushSender(
            @Value("${platform.push.public-key:}") String publicKey,
            @Value("${platform.push.private-key:}") String privateKey,
            @Value("${platform.public-url}") String subject,
            @Value("${platform.push.allowed-hosts:fcm.googleapis.com,updates.push.services.mozilla.com,push.services.mozilla.com,push.apple.com,notify.windows.com}")
                    String allowedHosts,
            @Value("${platform.push.insecure-hosts:}") String insecureHosts,
            Clock clock) {
        if (publicKey.isBlank() || privateKey.isBlank()) {
            LOG.warn("Push keys are not configured; using a temporary pair that changes on every restart");
            this.keys = WebPushCrypto.newKeys();
        } else {
            this.keys = new Keys(publicKey, privateKey);
        }
        this.subject = subject;
        this.allowedHosts = split(allowedHosts);
        this.insecureHosts = split(insecureHosts);
        this.clock = clock;
    }

    @Override
    public String publicKey() {
        return keys.publicKey();
    }

    @Override
    public boolean acceptsEndpoint(String endpoint) {
        try {
            var uri = URI.create(endpoint);
            var host = uri.getHost();
            if (host == null || uri.getUserInfo() != null) {
                return false;
            }
            var secure = "https".equals(uri.getScheme());
            var insecureAllowed = "http".equals(uri.getScheme()) && insecureHosts.contains(host);
            return (secure || insecureAllowed) && allowedHosts.stream().anyMatch(allowed -> host.equals(allowed) || host.endsWith("." + allowed));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    @Override
    public Outcome send(Subscription subscription, String title, String body, String url) {
        if (!acceptsEndpoint(subscription.endpoint())) {
            return Outcome.GONE;
        }
        var payload = "{\"title\":%s,\"body\":%s,\"url\":%s}".formatted(json(title), json(body), json(url)).getBytes(StandardCharsets.UTF_8);
        var endpoint = URI.create(subscription.endpoint());
        var audience = endpoint.getScheme() + "://" + endpoint.getAuthority();
        var token = WebPushCrypto.vapidToken(audience, subject, clock.instant().getEpochSecond(), keys);
        var request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(10))
                .header("TTL", "43200")
                .header("Urgency", "normal")
                .header("Content-Encoding", "aes128gcm")
                .header("Content-Type", "application/octet-stream")
                .header("Authorization", "vapid t=%s, k=%s".formatted(token, keys.publicKey()))
                .POST(HttpRequest.BodyPublishers.ofByteArray(WebPushCrypto.encrypt(payload, subscription.p256dh(), subscription.auth())))
                .build();
        try {
            var status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 404 || status == 410) {
                return Outcome.GONE;
            }
            return status >= 200 && status < 300 ? Outcome.DELIVERED : Outcome.FAILED;
        } catch (IOException failure) {
            LOG.warn("A push notification could not be delivered: {}", failure.getMessage());
            return Outcome.FAILED;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Outcome.FAILED;
        }
    }

    private static List<String> split(String hosts) {
        return Arrays.stream(hosts.split(",")).map(String::strip).filter(host -> !host.isEmpty()).toList();
    }

    private static String json(String text) {
        var escaped = new StringBuilder("\"");
        for (var character : text.toCharArray()) {
            switch (character) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                default -> {
                    if (character < 0x20) {
                        escaped.append("\\u%04x".formatted((int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.append('"').toString();
    }
}
