package com.businessplatform.sales.domain;

import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A price offer the business hands a buyer. It is not a receipt and takes nothing from stock. */
public final class QuoteModels {

    private QuoteModels() {}

    /** {@code EXPIRED} is never stored: it is an open quote past its date. */
    public enum QuoteStatus {
        OPEN,
        EXPIRED,
        CONVERTED,
        VOIDED
    }

    /** Who the quote is for when they are not in the customer list. Every part is optional. */
    public record QuoteBuyer(String firstNames, String paternalSurname, String maternalSurname, String phone) {}

    /** For a customer of the list ({@code customerId}) or someone named at the counter ({@code buyer}), or nobody. */
    public record QuoteRequest(UUID branchId, UUID customerId, QuoteBuyer buyer, List<LineRequest> lines) {}

    public record QuoteLineView(
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            long normalPriceCents,
            long unitPriceCents,
            long totalCents,
            PriceSource priceSource) {}

    public record QuoteSummary(
            UUID id, long number, String code, UUID branchId, UUID createdBy, String customerName, LocalDate validUntil, QuoteStatus status, long totalCents, Instant createdAt) {}

    public record QuoteDetail(
            UUID id,
            long number,
            String code,
            UUID branchId,
            UUID customerId,
            String customerName,
            QuoteBuyer buyer,
            LocalDate validUntil,
            QuoteStatus status,
            UUID saleId,
            long totalCents,
            Instant createdAt,
            UUID createdBy,
            String createdByName,
            List<QuoteLineView> lines) {}
}
