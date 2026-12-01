package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.SaleModels.DaySummary;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.ReturnDestination;
import com.businessplatform.sales.domain.SaleModels.ReturnKind;
import com.businessplatform.sales.domain.SaleModels.ReturnView;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.sales.domain.SaleModels.SaleRow;
import com.businessplatform.sales.domain.SaleModels.SaleSettings;
import com.businessplatform.sales.domain.SaleModels.ShortageView;
import com.businessplatform.sales.domain.SaleModels.UnregisteredItem;
import com.businessplatform.sales.domain.SaleModels.WalletPending;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface SaleStore {

    /** {@code productId} and {@code variantId} are null for an item sold before it was registered. */
    record NewLine(
            UUID id,
            UUID productId,
            UUID variantId,
            String productName,
            String variantName,
            String presentationName,
            long factor,
            long quantity,
            long baseQuantity,
            long listPriceCents,
            long unitPriceCents,
            long totalCents,
            long costCents,
            long shortageQuantity,
            boolean prescriptionVerified,
            List<String> serials,
            UUID attendedBy,
            long normalPriceCents,
            PriceSource priceSource) {

        /** A line at its normal price. */
        public NewLine(UUID id, UUID productId, UUID variantId, String productName, String variantName, String presentationName, long factor, long quantity,
                       long baseQuantity, long listPriceCents, long unitPriceCents, long totalCents, long costCents, long shortageQuantity,
                       boolean prescriptionVerified, List<String> serials, UUID attendedBy) {
            this(id, productId, variantId, productName, variantName, presentationName, factor, quantity, baseQuantity, listPriceCents, unitPriceCents,
                    totalCents, costCents, shortageQuantity, prescriptionVerified, serials, attendedBy, listPriceCents, PriceSource.NORMAL);
        }
    }

    record NewPayment(PaymentMethod method, long amountCents, Long tenderedCents, long changeCents, boolean walletConfirmed) {}

    record NewSale(
            UUID id,
            long number,
            UUID branchId,
            UUID soldBy,
            long subtotalCents,
            long discountCents,
            long totalCents,
            NewPayment payment,
            List<NewLine> lines,
            Instant soldAt,
            String offlineRef,
            boolean priceChanged,
            UUID customerId,
            UUID quoteId) {

        /** A sale recorded as it happens, at the counter with a connection. */
        public NewSale(UUID id, long number, UUID branchId, UUID soldBy, long subtotalCents, long discountCents, long totalCents, NewPayment payment, List<NewLine> lines) {
            this(id, number, branchId, soldBy, subtotalCents, discountCents, totalCents, payment, lines, null, null, false, null, null);
        }
    }

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** The sale that came from a device with this ticket reference, if it already arrived. */
    Optional<SaleDetail> findByOfflineRef(UUID businessId, String offlineRef);

    boolean branchExists(UUID businessId, UUID branchId);

    record BranchName(UUID id, String name, boolean main) {}

    List<BranchName> branchNames(UUID businessId);

    boolean activeStaff(UUID businessId, UUID personId);

    /** What this branch sold most during the last 30 days. */
    List<UUID> frequentProducts(UUID businessId, UUID branchId, int limit);

    /**
     * Whether a typed name names a registered product that needs a prescription, by the first word of that product's
     * name, without accents or capital letters. "amoxicilina genérica" matches "Amoxicilina 500 mg".
     */
    boolean namesPrescriptionProduct(UUID businessId, String typedName);

    /** Whether the business turned on lending to customers. */
    boolean usesCustomerCredit(UUID businessId);

    /** Whether the business turned on selling items it has not registered yet. */
    boolean usesMiscItems(UUID businessId);

    SaleSettings settings(UUID businessId);

    void changeSettings(UUID businessId, SaleSettings settings);

    List<WalletPending> walletsPending(UUID businessId, UUID branchId);

    /** False when the payment was already confirmed, already reviewed or never needed a review. */
    boolean reviewWallet(UUID businessId, UUID saleId, boolean received, String note, UUID reviewedBy);

    /** Holds the counter until the sale ends, so receipt numbers never repeat or skip. */
    long nextNumber(UUID businessId);

    void save(UUID businessId, NewSale sale);

    /** Names the operation that took the line's goods before the sale, so a return puts back the same lots. */
    void markStockOperation(UUID businessId, UUID saleLineId, UUID operationId);

    Optional<SaleDetail> find(UUID businessId, UUID saleId);

    /** A sale held until its return ends, with what was paid and what was lent. */
    record Returnable(
            UUID id,
            UUID branchId,
            UUID soldBy,
            Instant soldAt,
            long totalCents,
            long paidCents,
            PaymentMethod method,
            UUID customerId,
            long creditCents,
            WalletState wallet) {}

    /** Whether a Yape or Plin payment is known to have arrived. Any other method always arrived. */
    enum WalletState {
        ARRIVED,
        PENDING,
        MISSING
    }

    Optional<Returnable> lockForReturn(UUID businessId, UUID saleId);

    /** A sale line with what was already returned of it, in thousandths of its presentation. */
    record ReturnableLine(
            UUID id,
            UUID productId,
            UUID variantId,
            String productName,
            long factor,
            long quantity,
            long baseQuantity,
            long totalCents,
            long costCents,
            long returnedQuantity,
            List<String> serials,
            UUID stockOperationId) {}

    List<ReturnableLine> returnableLines(UUID businessId, UUID saleId);

    /** What earlier returns of this sale already took off the debt and gave back. */
    record Returned(boolean any, long creditCents, long refundCents) {}

    Returned returnedSoFar(UUID businessId, UUID saleId);

    long nextReturnNumber(UUID businessId);

    record NewReturn(
            UUID id,
            long number,
            UUID saleId,
            UUID branchId,
            ReturnKind kind,
            String reason,
            long totalCents,
            long creditCents,
            long refundCents,
            PaymentMethod refundMethod,
            UUID recordedBy) {}

    void insertReturn(UUID businessId, NewReturn sale);

    void insertReturnLine(
            UUID businessId, UUID returnId, UUID saleLineId, long quantity, long baseQuantity, long amountCents, ReturnDestination destination, List<String> serials);

    /** A null {@code soldBy} means every seller. Newest first. */
    List<SaleRow> salesBetween(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy, int limit);

    DaySummary summaryBetween(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy, boolean withProfit);

    List<ShortageView> pendingShortages(UUID businessId, UUID branchId);

    Optional<UUID> shortageBranch(UUID businessId, UUID shortageId);

    /** False when someone already reviewed it. */
    boolean reviewShortage(UUID businessId, UUID shortageId, UUID reviewedBy);

    List<UnregisteredItem> unregisteredItems(UUID businessId, UUID branchId);

    /** The branch of a miscellaneous item, whether or not it was already resolved. */
    Optional<UUID> unregisteredBranch(UUID businessId, UUID lineId);

    boolean productExists(UUID businessId, UUID productId);

    /** False when someone already resolved it. A null product means it will not be registered. */
    boolean resolveUnregistered(UUID businessId, UUID lineId, UUID productId, UUID resolvedBy);
}
