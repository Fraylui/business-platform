package com.businessplatform.inventory.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Goods moving from one branch to another: sent, on their way, then received or sent back. */
public final class TransferModels {

    private TransferModels() {}

    public enum TransferStatus {
        IN_TRANSIT,
        RECEIVED,
        RECEIVED_SHORT,
        CANCELLED
    }

    /** {@code quantity} is in thousandths of the presentation, as at the counter; {@code serials} only for goods tracked by serial. */
    public record TransferLineRequest(UUID productId, UUID variantId, UUID presentationId, long quantity, List<String> serials) {}

    /** {@code receiveNow} sends and receives in one step, for whoever can do both. */
    public record TransferRequest(UUID fromBranchId, UUID toBranchId, String note, List<TransferLineRequest> lines, boolean receiveNow) {}

    /** What arrived of one line; {@code reason} says why less arrived. */
    public record ReceivedLine(UUID lineId, long quantity, List<String> serials, String reason) {}

    /** {@code receivedQuantity} is null until it is received; {@code missingSerials} are the ones that did not arrive. */
    public record TransferLineView(
            UUID id,
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            Long receivedQuantity,
            String reason,
            List<String> serials,
            List<String> missingSerials) {}

    /** {@code valueCents} is what the goods cost, only for whoever may see costs. */
    public record TransferView(
            UUID id,
            long number,
            String code,
            UUID fromBranchId,
            String fromBranchName,
            UUID toBranchId,
            String toBranchName,
            TransferStatus status,
            String note,
            String sentByName,
            Instant sentAt,
            String closedByName,
            Instant closedAt,
            Long valueCents,
            List<TransferLineView> lines) {}

    public record TransferRow(
            UUID id, String code, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName, TransferStatus status, int lineCount,
            Instant sentAt, Instant closedAt) {}
}
