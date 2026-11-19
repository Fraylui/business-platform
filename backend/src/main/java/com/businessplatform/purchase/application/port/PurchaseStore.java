package com.businessplatform.purchase.application.port;

import com.businessplatform.purchase.domain.PurchaseModels.DocumentDraft;
import com.businessplatform.purchase.domain.PurchaseModels.Payable;
import com.businessplatform.purchase.domain.PurchaseModels.PurchasePaymentDraft;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseDetail;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseSummary;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDetail;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierSummary;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface PurchaseStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Empty when another supplier already has that document. */
    Optional<UUID> insertSupplier(UUID businessId, SupplierDraft draft, UUID createdBy);

    /** False when another supplier already has that document. */
    boolean updateSupplier(UUID businessId, UUID supplierId, SupplierDraft draft);

    /** Holds the supplier until the transaction ends. */
    boolean lockSupplier(UUID businessId, UUID supplierId);

    Optional<SupplierDetail> findSupplier(UUID businessId, UUID supplierId);

    /** Every word must appear in a name, the phone or the document, without accents or capital letters. */
    List<SupplierSummary> searchSuppliers(UUID businessId, String text, int limit);

    boolean usesTaxCredit(UUID businessId);

    void changeSettings(UUID businessId, boolean usesTaxCredit);

    boolean branchExists(UUID businessId, UUID branchId);

    /** Holds the counter until the purchase ends, so numbers never repeat or skip. */
    long nextNumber(UUID businessId);

    record NewPurchase(
            UUID id,
            long number,
            UUID supplierId,
            UUID branchId,
            LocalDate purchasedOn,
            DocumentDraft document,
            long totalCents,
            long taxCents,
            LocalDate dueOn,
            String note,
            UUID recordedBy) {}

    /** False when this supplier's document was already registered. */
    boolean insertPurchase(UUID businessId, NewPurchase purchase);

    record NewLine(
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String productName,
            String presentationName,
            long quantity,
            long baseQuantity,
            long totalCents,
            long costCents) {}

    void insertLine(UUID businessId, UUID purchaseId, int position, NewLine line);

    UUID insertPayment(UUID businessId, UUID purchaseId, UUID branchId, PurchasePaymentDraft payment, UUID recordedBy);

    /** What a purchase still owes, held until the payment ends. */
    record Owed(UUID id, UUID branchId, long totalCents, long paidCents) {}

    Optional<Owed> lockPurchase(UUID businessId, UUID purchaseId);

    Optional<PurchaseDetail> findPurchase(UUID businessId, UUID purchaseId);

    /** Newest first. */
    List<PurchaseSummary> branchPurchases(UUID businessId, UUID branchId, int limit);

    /** Everything still owed, what is due first at the top. */
    List<Payable> payables(UUID businessId, LocalDate today);

    void recordEvent(UUID businessId, UUID actorId, String action, String targetType, UUID targetId);
}
