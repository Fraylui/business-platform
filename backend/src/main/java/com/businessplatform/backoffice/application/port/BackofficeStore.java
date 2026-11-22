package com.businessplatform.backoffice.application.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The central database as the internal panel sees it: businesses, what they pay and the platform's own settings. */
public interface BackofficeStore {

    boolean isOperator(UUID personId);

    /** Makes operators of the registered people with these phones; returns how many are operators now among them. */
    int addOperators(List<String> phones);

    record PlatformSettings(int trialDays, int graceDays, long defaultPriceCents, String paymentInstructions) {}

    PlatformSettings settings();

    void saveSettings(PlatformSettings settings);

    /** A business as the panel lists it; the owner is whoever registered it. */
    record PanelBusinessRow(UUID id, String tradeName, String districtCode, LocalDate createdOn, Instant heldAt, String holdReason,
                       Long priceCents, LocalDate paidUntil, String note, String ownerName, String ownerPhone) {}

    List<PanelBusinessRow> businesses();

    Optional<PanelBusinessRow> business(UUID businessId);

    record SubscriptionPayment(UUID id, long amountCents, String method, LocalDate paidOn, LocalDate coversUntil, String reference,
                   String recordedBy, Instant recordedAt) {}

    List<SubscriptionPayment> payments(UUID businessId);

    /** {@code id} comes from the browser, so sending the same payment twice keeps one. */
    record NewSubscriptionPayment(UUID id, long amountCents, String method, LocalDate paidOn, LocalDate coversUntil, String reference) {}

    /** Keeps the payment and moves the paid date forward, never back; false when that payment was already kept. */
    boolean recordPayment(UUID businessId, NewSubscriptionPayment payment, UUID operatorId);

    void saveTerms(UUID businessId, Long priceCents, String note);

    long collectedBetween(LocalDate from, LocalDate until);

    void audit(UUID operatorId, String action, UUID businessId);
}
