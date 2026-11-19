package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface SaleStore {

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
            List<String> serials) {}

    record NewPayment(PaymentMethod method, long amountCents, Long tenderedCents, long changeCents) {}

    record NewSale(
            UUID id,
            long number,
            UUID branchId,
            UUID soldBy,
            long subtotalCents,
            long discountCents,
            long totalCents,
            NewPayment payment,
            List<NewLine> lines) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean branchExists(UUID businessId, UUID branchId);

    boolean allowsSaleWithoutStock(UUID businessId);

    void changeAllowSaleWithoutStock(UUID businessId, boolean allowed);

    /** Holds the counter until the sale ends, so receipt numbers never repeat or skip. */
    long nextNumber(UUID businessId);

    void save(UUID businessId, NewSale sale);

    Optional<SaleDetail> find(UUID businessId, UUID saleId);
}
