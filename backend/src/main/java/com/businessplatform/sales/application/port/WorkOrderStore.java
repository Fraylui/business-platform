package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.WorkOrderModels.ApprovalMethod;
import com.businessplatform.sales.domain.WorkOrderModels.ItemDecision;
import com.businessplatform.sales.domain.WorkOrderModels.ReceivedItem;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderRow;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderSettings;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderStatus;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderView;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Work orders are kept with the sales. Every write runs inside a transaction opened through {@link SaleStore}. */
public interface WorkOrderStore {

    boolean enabled(UUID businessId);

    WorkOrderSettings settings(UUID businessId);

    void saveSettings(UUID businessId, WorkOrderSettings settings);

    long nextNumber(UUID businessId);

    record NewWorkOrder(
            UUID id,
            long number,
            UUID branchId,
            String firstNames,
            String paternalSurname,
            String maternalSurname,
            String phone,
            ReceivedItem item,
            String problem,
            LocalDate promisedOn,
            UUID receivedBy) {}

    void insert(UUID businessId, NewWorkOrder order);

    record NewItem(
            UUID id,
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            long listPriceCents,
            long unitPriceCents,
            long totalCents,
            UUID attendedBy,
            List<String> serials) {}

    void insertItems(UUID businessId, UUID orderId, List<NewItem> items, UUID addedBy);

    void insertDecision(UUID businessId, UUID itemId, ItemDecision decision, ApprovalMethod method, String note, UUID decidedBy);

    void insertStatus(UUID businessId, UUID orderId, WorkOrderStatus status, String note, UUID saleId, UUID recordedBy);

    /** Held until the transaction ends, so two people never move the same order at once. */
    record Locked(UUID id, UUID branchId, WorkOrderStatus status) {

        public boolean closed() {
            return status == WorkOrderStatus.DELIVERED || status == WorkOrderStatus.CANCELLED;
        }
    }

    Optional<Locked> lock(UUID businessId, UUID orderId);

    /** One item with the customer's decision, to approve it or to charge it. */
    record Held(
            UUID id,
            UUID productId,
            UUID variantId,
            UUID presentationId,
            long quantity,
            long listPriceCents,
            long unitPriceCents,
            UUID attendedBy,
            List<String> serials,
            ItemDecision decision) {}

    List<Held> items(UUID businessId, UUID orderId);

    Optional<WorkOrderView> find(UUID businessId, UUID orderId);

    /** Open orders first, the oldest on top; then the closed ones, newest first. */
    List<WorkOrderRow> branchOrders(UUID businessId, UUID branchId);
}
