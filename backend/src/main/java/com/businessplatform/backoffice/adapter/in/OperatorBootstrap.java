package com.businessplatform.backoffice.adapter.in;

import com.businessplatform.backoffice.application.port.BackofficeStore;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Makes operators of the phones in {@code platform.operators}, at start. It is the only way to become one: there is
 * no endpoint for it. The accounts must already exist and still need two-step verification to enter the panel.
 */
@Component
class OperatorBootstrap implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(OperatorBootstrap.class);

    private final BackofficeStore store;
    private final String phones;

    OperatorBootstrap(BackofficeStore store, @Value("${platform.operators:}") String phones) {
        this.store = store;
        this.phones = phones;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        var list = Arrays.stream(phones.split(",")).map(String::strip).filter(phone -> phone.matches("9[0-9]{8}")).toList();
        if (!list.isEmpty()) {
            LOG.info("Platform operators configured: {} of {} accounts found", store.addOperators(list), list.size());
        }
    }
}
