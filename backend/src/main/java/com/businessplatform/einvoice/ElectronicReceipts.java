package com.businessplatform.einvoice;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may ask of electronic invoicing. Call {@link #issue} inside the transaction that records the
 * sale or the return: the number, the signature and the row are part of it, and nothing reaches the tax office until
 * that transaction commits.
 */
public interface ElectronicReceipts {

    /** What the counter may issue right now in this branch, so the screen offers only what will work. */
    Availability availability(UUID businessId, UUID branchId);

    IssuedReceipt issue(UUID businessId, IssueRequest request);

    Optional<IssuedReceipt> forSource(UUID businessId, UUID sourceId);

    /** Tells the owners that a receipt needed a credit note that could not be issued, and why. */
    void correctionMissed(UUID businessId, IssuedReceipt receipt, String why);

    enum Kind {
        RECEIPT,
        INVOICE,
        CREDIT_NOTE
    }

    /** {@code documentType} is NONE, DNI, RUC, FOREIGNER_CARD or PASSPORT. A receipt of up to S/ 700 may go without one. */
    record Buyer(String documentType, String documentNumber, String name) {

        public static Buyer anonymous() {
            return new Buyer("NONE", "-", "Cliente varios");
        }
    }

    record Availability(boolean enabled, boolean receipt, boolean invoice, String defaultDocument, String blockedReason) {

        public static Availability off() {
            return new Availability(false, false, false, "TICKET", null);
        }
    }

    /** A line of the sale as it was charged: thousandths of a unit and amounts with tax included. */
    record Line(UUID productId, String description, long quantityThousandths, long unitPriceCents, long totalCents) {
    }

    /** For a credit note, {@code corrects} is the receipt it corrects and {@code reasonCode} comes from SUNAT catalog 09. */
    record IssueRequest(Kind kind, String sourceType, UUID sourceId, UUID branchId, UUID actorId, Instant issuedAt,
                        Buyer buyer, List<Line> lines, UUID corrects, String reasonCode, String reason, long creditCents) {

        public IssueRequest {
            lines = List.copyOf(lines);
            if (creditCents < 0) {
                throw new IllegalArgumentException("Credit cannot be negative");
            }
        }

        /** A document paid in full, or a credit note. */
        public IssueRequest(Kind kind, String sourceType, UUID sourceId, UUID branchId, UUID actorId, Instant issuedAt,
                            Buyer buyer, List<Line> lines, UUID corrects, String reasonCode, String reason) {
            this(kind, sourceType, sourceId, branchId, actorId, issuedAt, buyer, lines, corrects, reasonCode, reason, 0);
        }
    }

    /** What the printed receipt shows. */
    record IssuedReceipt(UUID id, Kind kind, String series, long number, Instant issuedAt, Buyer buyer,
                         long taxedCents, long exemptCents, long unaffectedCents, long taxCents, long bagTaxCents, long payableCents,
                         String digest, String qr, String status, String issuerRuc, String issuerName, String issuerAddress,
                         Long creditCents, LocalDate creditDue) {

        public String code() {
            return series + "-" + number;
        }
    }
}
