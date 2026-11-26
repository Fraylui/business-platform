package com.businessplatform.inventory.application.port;

import com.businessplatform.inventory.domain.TransferModels.TransferRow;
import com.businessplatform.inventory.domain.TransferModels.TransferStatus;
import com.businessplatform.inventory.domain.TransferModels.TransferView;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Transfers between branches, inside each business's own database. */
public interface TransferStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    long nextNumber(UUID businessId);

    Optional<String> branchName(UUID businessId, UUID branchId);

    record NewTransfer(UUID id, long number, UUID fromBranchId, UUID toBranchId, String note, UUID sentBy, UUID sendOperationId) {}

    void insert(UUID businessId, NewTransfer transfer);

    /** The line's id is also the operation of the stock that left for it. */
    record NewLine(
            UUID id,
            int position,
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String productName,
            String variantName,
            String presentationName,
            long factor,
            long quantity,
            long baseQuantity,
            long valueCents,
            List<UUID> serialIds) {}

    void insertLine(UUID businessId, UUID transferId, NewLine line);

    record StoredLine(UUID id, UUID productId, UUID variantId, long factor, long quantity, long baseQuantity, long valueCents, List<UUID> serialIds) {}

    record StoredTransfer(UUID id, UUID fromBranchId, UUID toBranchId, TransferStatus status, List<StoredLine> lines) {}

    /** Holds the transfer until the transaction ends, so it is received or cancelled only once. */
    Optional<StoredTransfer> lock(UUID businessId, UUID transferId);

    void close(UUID businessId, UUID transferId, TransferStatus status, UUID closedBy, UUID closeOperationId);

    void saveReceived(UUID businessId, UUID lineId, long receivedQuantity, String reason);

    void markSerial(UUID businessId, UUID lineId, UUID serialId, boolean received);

    /** Serial numbers by id, for reading what a line carries. */
    List<String> serialNumbers(UUID businessId, Collection<UUID> serialIds);

    /** {@code withCost} false leaves the value out. */
    Optional<TransferView> view(UUID businessId, UUID transferId, boolean withCost);

    /** Newest first, only those that leave from or arrive at one of {@code branchIds}; null branches means every branch. */
    List<TransferRow> list(UUID businessId, Collection<UUID> branchIds, TransferStatus status, UUID branchId, int limit);
}
