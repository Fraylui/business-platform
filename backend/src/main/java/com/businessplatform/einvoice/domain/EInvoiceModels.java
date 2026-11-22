package com.businessplatform.einvoice.domain;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The shapes of an electronic receipt, named in the codes the tax office uses (SUNAT catalogs 01, 06 and 07). */
public final class EInvoiceModels {

    private EInvoiceModels() {
    }

    /** Catalog 01: what kind of document this is. */
    public enum ReceiptKind {
        INVOICE("01", 'F'),
        RECEIPT("03", 'B'),
        CREDIT_NOTE("07", ' ');

        private final String code;
        private final char letter;

        ReceiptKind(String code, char letter) {
            this.code = code;
            this.letter = letter;
        }

        public String code() {
            return code;
        }

        /** The first letter of its series; a credit note takes the letter of the document it corrects. */
        public char letter() {
            return letter;
        }
    }

    /** The business's tax regime decides which documents it may issue. Revenue caps live in settings, not here. */
    public enum TaxRegime {
        /** No RUC yet: internal tickets only. */
        NONE,
        /** Nuevo RUS: receipts and tickets, never invoices. */
        NRUS,
        RER,
        RMT,
        GENERAL;

        public boolean allows(ReceiptKind kind) {
            return switch (this) {
                case NONE -> false;
                case NRUS -> kind == ReceiptKind.RECEIPT || kind == ReceiptKind.CREDIT_NOTE;
                case RER, RMT, GENERAL -> true;
            };
        }
    }

    /** Catalog 06: the buyer's identity document. */
    public enum DocumentType {
        NONE("0"),
        DNI("1"),
        FOREIGNER_CARD("4"),
        RUC("6"),
        PASSPORT("7");

        private final String code;

        DocumentType(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    /** Catalog 07, reduced to the three cases a counter business meets, with the tax code (catalog 05) each one uses. */
    public enum TaxTreatment {
        TAXED("10", "1000", "IGV", "VAT"),
        EXEMPT("20", "9997", "EXO", "VAT"),
        UNAFFECTED("30", "9998", "INA", "FRE");

        private final String code;
        private final String taxId;
        private final String taxName;
        private final String taxTypeCode;

        TaxTreatment(String code, String taxId, String taxName, String taxTypeCode) {
            this.code = code;
            this.taxId = taxId;
            this.taxName = taxName;
            this.taxTypeCode = taxTypeCode;
        }

        public String code() {
            return code;
        }

        public String taxId() {
            return taxId;
        }

        public String taxName() {
            return taxName;
        }

        public String taxTypeCode() {
            return taxTypeCode;
        }
    }

    /** Where a receipt is in its life. A status only moves forward; a rejected number is never reused. */
    public enum ReceiptStatus {
        SIGNED,
        IN_SUMMARY,
        ACCEPTED,
        OBSERVED,
        REJECTED,
        VOID_REQUESTED,
        VOIDED;

        public boolean canMoveTo(ReceiptStatus next) {
            return next(this).contains(next);
        }

        private static Set<ReceiptStatus> next(ReceiptStatus from) {
            return switch (from) {
                case SIGNED -> EnumSet.of(IN_SUMMARY, ACCEPTED, OBSERVED, REJECTED);
                case IN_SUMMARY -> EnumSet.of(SIGNED, ACCEPTED, OBSERVED, REJECTED);
                case ACCEPTED, OBSERVED -> EnumSet.of(VOID_REQUESTED);
                case VOID_REQUESTED -> EnumSet.of(VOIDED, ACCEPTED, OBSERVED);
                case REJECTED, VOIDED -> EnumSet.noneOf(ReceiptStatus.class);
            };
        }
    }

    /** What an answer from the tax office means for the receipt that was sent. */
    public enum SunatOutcome {
        ACCEPTED,
        OBSERVED,
        REJECTED,
        /** The office already has this number: ask for its status instead of sending it again. */
        ALREADY_RECEIVED,
        /** Nothing was decided (office down, timeout, malformed call): send again later. */
        RETRY
    }

    public record Buyer(DocumentType documentType, String documentNumber, String name) {

        private static final Buyer ANONYMOUS = new Buyer(DocumentType.NONE, "-", "Cliente varios");

        public static Buyer anonymous() {
            return ANONYMOUS;
        }
    }

    /**
     * One line as the sale left it: the quantity in thousandths (so goods sold by weight fit), the final unit price and
     * the line total the buyer paid, both tax included, in cents.
     */
    public record LineInput(long quantityThousandths, long unitPriceCents, long totalCents, TaxTreatment treatment, int taxRateBasisPoints,
                            long bagTaxPerUnitCents) {

        public LineInput(long quantityThousandths, long unitPriceCents, long totalCents, TaxTreatment treatment, int taxRateBasisPoints) {
            this(quantityThousandths, unitPriceCents, totalCents, treatment, taxRateBasisPoints, 0);
        }
    }

    /** One line with the tax taken out: value without tax, the tax, and what the buyer pays. */
    public record LineAmounts(long quantityThousandths, long unitPriceCents, TaxTreatment treatment, int taxRateBasisPoints,
                              long valueCents, long taxCents, long totalCents, long bagTaxCents, long bagTaxPerUnitCents) {
    }

    /** {@code taxRateBasisPoints} is the one IGV rate of the taxed lines, or 0 when there are none. */
    public record Totals(List<LineAmounts> lines, long taxedCents, long exemptCents, long unaffectedCents,
                         long taxCents, long payableCents, long bagTaxCents, int taxRateBasisPoints) {
    }

    /** How a business charges IGV: the general rate, or the reduced rate the law gives small restaurants and hotels. */
    public enum IgvPlan {
        GENERAL,
        MYPE_REDUCED
    }
}
