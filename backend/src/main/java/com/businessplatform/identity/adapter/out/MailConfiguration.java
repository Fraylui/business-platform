package com.businessplatform.identity.adapter.out;

import com.businessplatform.identity.MailSender;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Uses Resend once a key and sender exist; until then messages are dropped with a warning. */
@Configuration(proxyBeanMethods = false)
class MailConfiguration {

    private static final Logger log = LoggerFactory.getLogger(MailConfiguration.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @Bean
    MailSender mailSender(
            @Value("${platform.mail.resend-api-key:}") String apiKey, @Value("${platform.mail.from:}") String from) {
        if (apiKey.isBlank() || from.isBlank()) {
            return mail -> log.warn("Mail delivery is not configured, so an account message was not sent");
        }
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requestFactory.setReadTimeout(TIMEOUT);
        var client = RestClient.builder()
                .baseUrl("https://api.resend.com")
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .build();
        return mail -> client.post()
                .uri("/emails")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("from", from, "to", List.of(mail.to()), "subject", mail.subject(), "text", mail.text()))
                .retrieve()
                .toBodilessEntity();
    }
}
