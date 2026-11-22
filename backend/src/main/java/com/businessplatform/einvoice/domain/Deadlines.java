package com.businessplatform.einvoice.domain;

import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import java.time.LocalDate;

/**
 * How many calendar days the tax office gives after the issue day. They are data, not constants, so a new rule
 * changes a setting instead of the code.
 */
public record Deadlines(int invoiceDays, int receiptDays, int voidDays) {

    public Deadlines {
        if (invoiceDays < 0 || receiptDays < 0 || voidDays < 0) {
            throw new IllegalArgumentException("A deadline cannot be negative");
        }
    }

    /** Invoices: 3 days. Receipts in the daily summary and voiding notices: 7 days. */
    public static Deadlines standard() {
        return new Deadlines(3, 7, 7);
    }

    /** Credit notes follow the document they correct; an invoice note is sent like an invoice. */
    public LocalDate lastDayToSend(ReceiptKind kind, LocalDate issued) {
        return issued.plusDays(kind == ReceiptKind.RECEIPT ? receiptDays : invoiceDays);
    }

    public LocalDate lastDayToVoid(LocalDate issued) {
        return issued.plusDays(voidDays);
    }
}
