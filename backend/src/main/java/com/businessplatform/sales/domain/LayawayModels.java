package com.businessplatform.sales.domain;

import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Goods held for a customer who pays in installments, until they are delivered or the layaway is cancelled. */
public final class LayawayModels {

    private LayawayModels() {}

    public enum LayawayStatus {
        OPEN,
        DELIVERED,
        CANCELLED
    }

    /** Only the customer's names are asked for. */
    public record LayawayCustomer(String firstNames, String paternalSurname, String maternalSurname) {}

    public record LayawayPayment(PaymentMethod method, long amountCents) {}

    public record LayawayRequest(UUID branchId, LayawayCustomer customer, LocalDate dueOn, List<LineRequest> lines, LayawayPayment payment) {}

    /** Without an amount, everything paid is given back; without a method, it goes back the way most of it came in. */
    public record CancelRequest(String reason, Long refundCents, PaymentMethod refundMethod) {}

    public record LayawayRow(
            UUID id,
            String code,
            String customerName,
            long totalCents,
            long paidCents,
            LocalDate dueOn,
            LayawayStatus status,
            boolean overdue,
            Instant createdAt,
            String firstProductName,
            int lineCount) {}

    public record LayawayLineView(
            UUID id, String productName, String variantName, String presentationName, long quantity, long unitPriceCents, long totalCents, List<String> serials) {}

    public record LayawayPaymentView(UUID id, PaymentMethod method, long amountCents, Instant recordedAt, String recordedByName) {}

    public record LayawayView(
            UUID id,
            String code,
            UUID branchId,
            String customerName,
            long totalCents,
            long paidCents,
            long balanceCents,
            LocalDate dueOn,
            LayawayStatus status,
            boolean overdue,
            Instant createdAt,
            String createdByName,
            List<LayawayLineView> lines,
            List<LayawayPaymentView> payments,
            Instant closedAt,
            String closedByName,
            String reason,
            long refundCents,
            PaymentMethod refundMethod,
            UUID saleId,
            String saleCode) {}
}
