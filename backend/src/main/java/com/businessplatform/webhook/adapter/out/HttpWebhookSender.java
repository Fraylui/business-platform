package com.businessplatform.webhook.adapter.out;

import com.businessplatform.webhook.application.port.WebhookSender;
import com.businessplatform.webhook.domain.WebhookRules;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Sends webhooks with no redirects and short timeouts. Every address the name resolves to must be public, checked right
 * before sending, so a name that later points inside the network is refused.
 */
@Component
class HttpWebhookSender implements WebhookSender {

    private static final Duration CONNECT = Duration.ofSeconds(3);
    private static final Duration RESPONSE = Duration.ofSeconds(5);

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(CONNECT)
            .build();

    @Override
    public Result post(String url, String body, Map<String, String> headers) {
        URI uri;
        try {
            uri = WebhookRules.validatedUrl(url);
            var addresses = InetAddress.getAllByName(uri.getHost());
            if (addresses.length == 0 || !Arrays.stream(addresses).allMatch(WebhookRules::isPublic)) {
                return new Result(null, true);
            }
        } catch (UnknownHostException | RuntimeException refused) {
            return new Result(null, true);
        }
        var request = HttpRequest.newBuilder(uri)
                .timeout(RESPONSE)
                .header("Content-Type", "application/json")
                .header("User-Agent", "Darrev-Webhooks/1");
        headers.forEach(request::header);
        try {
            var response = client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.discarding());
            return new Result(response.statusCode(), false);
        } catch (IOException exception) {
            return new Result(null, false);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return new Result(null, false);
        }
    }
}
