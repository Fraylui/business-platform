package com.businessplatform.sales.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The vocabulary of a sale. Quantities are thousandths of a presentation and money is in cents. */
public final class SaleModels {

    private SaleModels() {}

    public enum PaymentMethod {
        CASH,
        YAPE,
        PLIN,
        TRANSFER,
        CARD
    }

    /** {@code seenPriceCents} is the list price on screen. {@code unitPriceCents} is only sent for a discount. */
    public record LineRequest(
            UUID productId,
            UUID variantId,
            UUID presentationId,
            long quantity,
            long seenPriceCents,
            Long unitPriceCents,
            List<String> serials,
            boolean prescriptionVerified) {}

    /** Without {@code tenderedCents}, cash is taken as the exact amount. */
    public record PaymentRequest(PaymentMethod method, Long tenderedCents) {}

    public record SaleRequest(UUID branchId, List<LineRequest> lines, PaymentRequest payment) {}

    public record SaleLineView(
            UUID id,
            UUID productId,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            long listPriceCents,
            long unitPriceCents,
            long totalCents,
            long shortageQuantity,
            List<String> serials) {}

    public record SalePaymentView(PaymentMethod method, long amountCents, Long tenderedCents, long changeCents) {}

    public record SaleDetail(
            UUID id,
            long number,
            String code,
            Instant soldAt,
            UUID branchId,
            UUID soldBy,
            String soldByName,
            long subtotalCents,
            long discountCents,
            long totalCents,
            SalePaymentView payment,
            List<SaleLineView> lines) {}

    public record SaleSettings(boolean allowSaleWithoutStock) {}
}
