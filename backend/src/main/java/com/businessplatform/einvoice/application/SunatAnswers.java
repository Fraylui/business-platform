package com.businessplatform.einvoice.application;

import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Access;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer;
import com.businessplatform.tenancy.SecretSealer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** What sending one receipt and sending a summary share: how long to wait, how to word an answer, how to sign in to SUNAT. */
final class SunatAnswers {

    static final List<Duration> RETRIES = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6));

    private SunatAnswers() {
    }

    /** The wait before attempt number {@code attempts + 1}: growing, then every six hours. */
    static Duration waitAfter(int attempts) {
        return RETRIES.get(Math.min(attempts, RETRIES.size()) - 1);
    }

    /** The description and every remark of an answer, in one line to keep with the receipt. */
    static String note(Answer answer) {
        var text = answer.description() == null ? "" : answer.description();
        if (!answer.notes().isEmpty()) {
            text = text + (text.isEmpty() ? "" : " · ") + String.join(" · ", answer.notes());
        }
        return text.isBlank() ? null : text;
    }

    static String shorten(String text) {
        if (text == null || text.isBlank()) {
            return "sin detalle";
        }
        return text.length() > 160 ? text.substring(0, 160) + "…" : text;
    }

    /** The test environment always uses SUNAT's public test user; production opens the business's sealed SOL password. */
    static Access access(EInvoiceStore store, SecretSealer sealer, UUID businessId) {
        var profile = store.profile(businessId);
        var credential = store.credential(businessId);
        var production = "PRODUCTION".equals(credential.environment());
        var password = production && credential.hasSol()
                ? sealer.open(credential.solPasswordSealed(), EInvoiceSetupUseCases.solContext(businessId)) : null;
        return new Access(production, profile.ruc(), credential.solUser(), password);
    }
}
