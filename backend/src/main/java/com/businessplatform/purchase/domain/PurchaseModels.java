package com.businessplatform.purchase.domain;

import com.businessplatform.cash.SaleCash.Method;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The vocabulary of purchases. Quantities are thousandths of a presentation and money is in cents, IGV included unless said. */
public final class PurchaseModels {

    private PurchaseModels() {}

    /** Factura, boleta, guía de remisión or nota de venta. */
    public enum DocumentType {
        INVOICE,
        RECEIPT,
        DELIVERY_NOTE,
        SALE_NOTE
    }

    /** Type, series and number are kept apart. The series is optional because some notes have none. */
    public record DocumentDraft(DocumentType type, String series, String number) {}

    /** {@code totalCents} is what this line cost, as printed on the supplier's document. */
    public record LineDraft(
            UUID productId, UUID variantId, UUID presentationId, long quantity, long totalCents, String lotCode, LocalDate expiresOn, List<String> serials) {}

    /** {@code fromRegister} means the cash leaves the drawer of the branch. Only cash can. */
    public record PurchasePaymentDraft(Method method, long amountCents, boolean fromRegister, String note) {}

    /** A new price accepted while registering the purchase, only if the price is still the one the person saw. */
    public record PriceChangeDraft(UUID productId, UUID presentationId, long seenPriceCents, long newPriceCents) {}

    public record PurchaseDraft(
            UUID branchId,
            UUID supplierId,
            LocalDate purchasedOn,
            DocumentDraft document,
            List<LineDraft> lines,
            PurchasePaymentDraft payment,
            LocalDate dueOn,
            String note,
            List<PriceChangeDraft> priceChanges) {}

    /** {@code costCents} is what entered the shelf: the total, or the total without IGV when the business recovers it. */
    public record PurchaseLineView(
            UUID id, UUID productId, String productName, String presentationName, long quantity, long baseQuantity, long totalCents, long costCents) {}

    public record PurchasePaymentView(UUID id, Method method, long amountCents, boolean fromRegister, String note, Instant paidAt, String paidByName) {}

    public record PurchaseDetail(
            UUID id,
            String code,
            UUID branchId,
            UUID supplierId,
            String supplierName,
            LocalDate purchasedOn,
            DocumentType documentType,
            String documentSeries,
            String documentNumber,
            boolean withoutDocument,
            long totalCents,
            long taxCents,
            long paidCents,
            long owedCents,
            LocalDate dueOn,
            String note,
            Instant recordedAt,
            String recordedByName,
            List<PurchaseLineView> lines,
            List<PurchasePaymentView> payments) {}

    public record PurchaseSummary(
            UUID id, String code, String supplierName, LocalDate purchasedOn, boolean withoutDocument, long totalCents, long owedCents, LocalDate dueOn) {}

    /** A purchase still owed. {@code daysToDue} is negative when it is late. */
    public record Payable(
            UUID purchaseId,
            String code,
            UUID branchId,
            UUID supplierId,
            String supplierName,
            LocalDate purchasedOn,
            LocalDate dueOn,
            long totalCents,
            long owedCents,
            boolean overdue,
            long daysToDue) {}

    public record PurchaseSettings(boolean usesTaxCredit) {}

    public record SupplierPaymentResult(UUID paymentId, long owedCents) {}
}
