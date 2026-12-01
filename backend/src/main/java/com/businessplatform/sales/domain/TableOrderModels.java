package com.businessplatform.sales.domain;

import com.businessplatform.sales.domain.SaleModels.ReceiptChoice;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An order kept open while the customer eats, at a table or to take away. Quantities are in thousandths, as in a sale. */
public final class TableOrderModels {

    private TableOrderModels() {}

    public enum OrderStatus {
        OPEN,
        CLOSED,
        VOID
    }

    public enum LineStatus {
        OPEN,
        CHARGED,
        VOID
    }

    public enum KitchenStatus {
        PENDING,
        READY
    }

    /** Either a table or takeaway, never both. */
    public record OpenOrderRequest(UUID branchId, UUID tableId, boolean takeaway, String customerName) {}

    /** Without {@code variantId} the product's only variant is used; without {@code presentationId}, its first presentation. */
    public record RoundLineRequest(UUID productId, UUID variantId, UUID presentationId, long quantity, String note, List<UUID> choices) {}

    public record RoundRequest(List<RoundLineRequest> lines) {}

    /** {@code cooked} says whether the kitchen already made it: what was cooked is a loss, what was not goes back. */
    public record VoidLineRequest(String reason, boolean cooked) {}

    public record MoveRequest(UUID tableId) {}

    public record OrderLineView(
            UUID id,
            int round,
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String name,
            long quantity,
            long unitPriceCents,
            long totalCents,
            String note,
            LineStatus status,
            KitchenStatus kitchenStatus,
            boolean stockTaken,
            UUID saleId,
            String voidReason,
            UUID parentLineId) {}

    /** {@code openTotalCents} is what is still to be charged: open lines only. */
    public record OrderView(
            UUID id,
            String code,
            UUID branchId,
            UUID tableId,
            String tableName,
            Integer takeawayNumber,
            String customerName,
            UUID waiterId,
            String waiterName,
            OrderStatus status,
            int rounds,
            Instant openedAt,
            Instant closedAt,
            long openTotalCents,
            List<OrderLineView> lines) {}

    /** Without {@code lineIds}, every open line is charged. Each part charged is a sale with its own receipt. */
    public record OrderChargeRequest(List<UUID> lineIds, SalePayment payment, ReceiptChoice receipt) {}

    public record OrderCharge(OrderView order, SaleDetail sale) {}

    public record BillLine(String name, long quantity, long unitPriceCents, long totalCents) {}

    /** What the table still owes, printed for the customer to check. It is not a receipt. */
    public record Bill(String orderCode, String tableName, Integer takeawayNumber, String waiterName, Instant printedAt, List<BillLine> lines,
                       long totalCents, String notice) {}

    public record KitchenLine(UUID id, String name, long quantity, String note) {}

    /** One round the kitchen still has to finish, oldest first. */
    public record KitchenRound(
            UUID orderId, String orderCode, String tableName, Integer takeawayNumber, String customerName, String waiterName, int round, Instant sentAt,
            List<KitchenLine> lines) {}
}
