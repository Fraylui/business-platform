package com.businessplatform.webhook.application.port;

import java.util.Map;

/** Posts a signed body to an address after checking, again, that it resolves only to public internet addresses. */
public interface WebhookSender {

    /** The response code, or empty when the address could not be reached or was refused before sending. */
    record Result(Integer responseCode, boolean refused) {

        public boolean delivered() {
            return responseCode != null && responseCode >= 200 && responseCode < 300;
        }
    }

    Result post(String url, String body, Map<String, String> headers);
}
