package com.businessplatform.webhook.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import java.net.InetAddress;
import java.util.List;
import org.junit.jupiter.api.Test;

class WebhookRulesTests {

    @Test
    void acceptsOnlyPublicHttpsAddresses() {
        assertThat(WebhookRules.validatedUrl("https://hooks.example.com/darrev").getHost()).isEqualTo("hooks.example.com");
        for (var bad : List.of("http://example.com", "https://user:pw@example.com", "https://example.com:8080/x", "https://localhost/x", "ftp://x", "https://x.internal/a", "nada")) {
            assertThatThrownBy(() -> WebhookRules.validatedUrl(bad)).as(bad).isInstanceOf(DomainException.class);
        }
    }

    @Test
    void refusesEveryPrivateOrLocalAddress() throws Exception {
        for (var address : List.of("127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1", "224.0.0.1")) {
            assertThat(WebhookRules.isPublic(InetAddress.getByName(address))).as(address).isFalse();
        }
        assertThat(WebhookRules.isPublic(InetAddress.getByName("93.184.216.34"))).isTrue();
        assertThat(WebhookRules.isPublic(InetAddress.getByName("2606:2800:220:1::1"))).isTrue();
    }

    @Test
    void signsTheTimeAndTheBody() {
        // The same digest any HMAC-SHA256 library gives for "1700000000.{\"a\":1}" with the key "secreto".
        assertThat(WebhookRules.signature("secreto", 1_700_000_000L, "{\"a\":1}")).isEqualTo("t=1700000000,v1=b066ea5660a5cec64764b2352f7f0817fd722e527a09b7225028bb29454d1595");
        assertThat(WebhookRules.signature("secreto", 1, "x")).isNotEqualTo(WebhookRules.signature("otro", 1, "x"));
    }

    @Test
    void retriesSixTimesThenGivesUp() {
        assertThat(WebhookRules.retryAfter(1)).hasMinutes(1);
        assertThat(WebhookRules.retryAfter(6)).hasHours(12);
        assertThat(WebhookRules.retryAfter(7)).isNull();
        assertThatThrownBy(() -> WebhookRules.validatedEvents(List.of("sale.deleted"))).isInstanceOf(DomainException.class);
    }
}
