package com.businessplatform.sales.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A job received at a workshop: what came in, what was offered, what the customer approved and how it ended. */
public final class WorkOrderModels {

    private WorkOrderModels() {}

    public enum WorkOrderStatus {
        RECEIVED,
        QUOTED,
        IN_PROGRESS,
        READY,
        DELIVERED,
        CANCELLED
    }

    public enum ItemDecision {
        PENDING,
        APPROVED,
        DECLINED
    }

    public enum ApprovalMethod {
        IN_PERSON,
        WHATSAPP,
        CALL,
        SIGNED
    }

    /** Only names and an optional mobile are asked for. */
    public record WorkOrderCustomer(String firstNames, String paternalSurname, String maternalSurname, String phone) {}

    /** What was received: a vehicle, a phone or any other equipment, and the state it came in. */
    public record ReceivedItem(
            String description, String plate, String brand, String model, Integer mileage, String serial, String condition, String accessories) {}

    public record WorkOrderRequest(UUID branchId, WorkOrderCustomer customer, ReceivedItem item, String problem, LocalDate promisedOn) {}

    public record WorkOrderSettings(boolean requireSignature) {}

    public record WorkOrderItemView(
            UUID id,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            long listPriceCents,
            long unitPriceCents,
            long totalCents,
            UUID attendedBy,
            String attendedByName,
            List<String> serials,
            ItemDecision decision,
            ApprovalMethod approvalMethod,
            String decisionNote,
            Instant decidedAt,
            String decidedByName) {}

    public record WorkOrderStep(WorkOrderStatus status, String note, Instant recordedAt, String recordedByName) {}

    /** {@code quotedCents} adds every item offered; {@code approvedCents} only what the customer accepted. */
    public record WorkOrderView(
            UUID id,
            String code,
            UUID branchId,
            WorkOrderStatus status,
            String customerName,
            String phone,
            ReceivedItem item,
            String problem,
            LocalDate promisedOn,
            Instant receivedAt,
            String receivedByName,
            List<WorkOrderItemView> items,
            long quotedCents,
            long approvedCents,
            int pendingCount,
            List<WorkOrderStep> steps,
            UUID saleId,
            String saleCode) {}

    public record WorkOrderRow(
            UUID id,
            String code,
            WorkOrderStatus status,
            String customerName,
            String description,
            String plate,
            long approvedCents,
            int pendingCount,
            LocalDate promisedOn,
            Instant receivedAt) {}
}
