package com.businessplatform.einvoice.domain;

import com.businessplatform.einvoice.domain.EInvoiceModels.Buyer;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineAmounts;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.Totals;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

/** Everything a receipt says, fixed at the moment it is issued, ready to be written as UBL 2.1. */
public record ReceiptDocument(Issuer issuer, ReceiptKind kind, String series, long number, LocalDate issueDate, LocalTime issueTime,
                              Buyer buyer, List<Line> lines, Totals totals, Correction correction, Credit credit) {

    public ReceiptDocument {
        Objects.requireNonNull(issuer);
        Objects.requireNonNull(kind);
        lines = List.copyOf(lines);
        if (lines.size() != totals.lines().size()) {
            throw new IllegalArgumentException("Every line needs its amounts");
        }
        if (credit != null && (kind != ReceiptKind.INVOICE || credit.pendingCents() <= 0 || credit.pendingCents() > totals.payableCents()
                || !credit.dueDate().isAfter(issueDate))) {
            throw new IllegalArgumentException("Only an invoice is on credit, for part of its total, due after it is issued");
        }
        if ((kind == ReceiptKind.CREDIT_NOTE) != (correction != null)) {
            throw new IllegalArgumentException("Only a credit note corrects another document");
        }
    }

    /** Paid in full: no credit. */
    public ReceiptDocument(Issuer issuer, ReceiptKind kind, String series, long number, LocalDate issueDate, LocalTime issueTime,
                           Buyer buyer, List<Line> lines, Totals totals, Correction correction) {
        this(issuer, kind, series, number, issueDate, issueTime, buyer, lines, totals, correction, null);
    }

    /** What an invoice on credit still owes, in one installment due on {@code dueDate}. */
    public record Credit(long pendingCents, LocalDate dueDate) {
    }

    /** The business that issues: who it is for the tax office and where its tax address is. */
    public record Issuer(String ruc, String legalName, String tradeName, String address, String ubigeo) {
    }

    /** What the buyer sees on a line; the amounts live in {@link Totals}. */
    public record Line(String code, String description, String unitCode) {
    }

    /** Catalog 09: why a credit note corrects a document (01 voided operation, 06 full return, 07 return by item). */
    public record Correction(ReceiptKind correctedKind, String correctedSeries, long correctedNumber, String reasonCode, String reason) {

        public String correctedId() {
            return correctedSeries + "-" + correctedNumber;
        }
    }

    public String id() {
        return series + "-" + number;
    }

    /** The name the tax office expects for the file: RUC-TYPE-SERIES-NUMBER. */
    public String fileName() {
        return issuer.ruc() + "-" + kind.code() + "-" + id();
    }

    public LineAmounts amounts(int index) {
        return totals.lines().get(index);
    }
}
