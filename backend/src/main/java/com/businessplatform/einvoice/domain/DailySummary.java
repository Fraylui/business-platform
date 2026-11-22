package com.businessplatform.einvoice.domain;

import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import java.time.LocalDate;
import java.util.List;

/**
 * The daily summary (RC) that reports receipts and their credit notes to the tax office. Every line was issued on the
 * same {@code referenceDate}; the summary itself is generated on {@code issueDate} and numbered within that day.
 */
public record DailySummary(ReceiptDocument.Issuer issuer, LocalDate referenceDate, LocalDate issueDate, int sequence, List<SummaryLine> lines) {

    public static final int MAX_LINES = 500;

    public DailySummary {
        lines = List.copyOf(lines);
        if (lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new IllegalArgumentException("A summary has between 1 and " + MAX_LINES + " lines");
        }
        if (sequence < 1 || sequence > 99_999) {
            throw new IllegalArgumentException("Summary sequence out of range");
        }
    }

    /** Condition 1 adds the document; 3 voids one already reported. */
    public record SummaryLine(ReceiptKind kind, String series, long number, String buyerDocType, String buyerDocNumber, int condition,
                       long taxedCents, long exemptCents, long unaffectedCents, long taxCents, long payableCents,
                       ReceiptKind correctedKind, String correctedSeries, Long correctedNumber, int taxRateBasisPoints, long bagTaxCents) {
    }

    public String id() {
        return "RC-" + issueDate.toString().replace("-", "") + "-" + sequence;
    }

    public String fileName() {
        return issuer.ruc() + "-" + id();
    }
}
