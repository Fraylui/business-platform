package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.TableOrderModels.KitchenRound;
import com.businessplatform.sales.domain.TableOrderModels.KitchenStatus;
import com.businessplatform.sales.domain.TableOrderModels.LineStatus;
import com.businessplatform.sales.domain.TableOrderModels.OrderStatus;
import com.businessplatform.sales.domain.TableOrderModels.OrderView;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Open orders of one business and their lines. */
public interface TableOrderStore {

    record NewOrder(long number, UUID branchId, UUID tableId, Integer takeawayNumber, String customerName, UUID waiterId) {}

    record NewLine(
            UUID orderId, int round, UUID productId, UUID variantId, UUID presentationId, String itemName, long factor, long quantity, long baseQuantity,
            long unitPriceCents, String note, UUID addedBy, UUID parentLineId, boolean takesStock) {}

    record LockedOrder(UUID id, UUID branchId, UUID tableId, OrderStatus status, int rounds, int lines, UUID waiterId) {}

    record StoredLine(
            UUID id, UUID orderId, int round, UUID productId, UUID variantId, UUID presentationId, long quantity, long baseQuantity, long unitPriceCents,
            LineStatus status, KitchenStatus kitchenStatus, boolean stockTaken, long stockCostCents, UUID parentLineId, boolean takesStock) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Which of the food abilities the business has on. */
    Set<String> foodAbilities(UUID businessId);

    boolean branchExists(UUID businessId, UUID branchId);

    boolean activeTableOf(UUID businessId, UUID branchId, UUID tableId);

    long nextNumber(UUID businessId);

    int nextTakeawayNumber(UUID businessId, UUID branchId, LocalDate day);

    /** Fails with a conflict when the table already has an open order. */
    UUID insertOrder(UUID businessId, NewOrder order);

    Optional<LockedOrder> lockOrder(UUID businessId, UUID orderId);

    UUID insertLine(UUID businessId, NewLine line);

    void markStockTaken(UUID businessId, UUID lineId, long costCents);

    void setRounds(UUID businessId, UUID orderId, int rounds);

    /** Fails with a conflict when the new table already has an open order. */
    void moveTo(UUID businessId, UUID orderId, UUID tableId);

    Optional<OrderView> order(UUID businessId, UUID orderId);

    List<OrderView> openOrders(UUID businessId, UUID branchId);

    Optional<StoredLine> line(UUID businessId, UUID orderId, UUID lineId);

    List<StoredLine> lines(UUID businessId, UUID orderId);

    /** Voids a line that is still open; returns how many changed. */
    int voidLine(UUID businessId, UUID lineId, String reason, boolean cooked, UUID actorId);

    /** Marks the lines of a round ready; returns how many changed. */
    int markRoundReady(UUID businessId, UUID orderId, int round);

    List<KitchenRound> kitchen(UUID businessId, UUID branchId);

    /** Charges open lines with the sale; returns how many changed, fewer than asked when another sale took some first. */
    int charge(UUID businessId, List<UUID> lineIds, UUID saleId);

    /** Voids an open line of a menu together with its parent; returns how many changed. */
    int voidChildren(UUID businessId, UUID parentLineId, String reason, boolean cooked, UUID actorId);

    /** Closes the order when it has no open lines left: CLOSED if something was charged, VOID if everything was voided. */
    void closeIfDone(UUID businessId, UUID orderId);

    /** Voids an open order that has no dish on it, opened by mistake; false when it has dishes. */
    boolean cancelEmpty(UUID businessId, UUID orderId);

    int openOrdersCount(UUID businessId, UUID branchId);
}
