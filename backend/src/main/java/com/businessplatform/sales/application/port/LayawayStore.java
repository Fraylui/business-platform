package com.businessplatform.sales.application.port;

import com.businessplatform.sales.application.port.SaleStore.NewLine;
import com.businessplatform.sales.domain.LayawayModels.LayawayRow;
import com.businessplatform.sales.domain.LayawayModels.LayawayStatus;
import com.businessplatform.sales.domain.LayawayModels.LayawayView;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Layaways are kept with the sales. Every write runs inside a transaction opened through {@link SaleStore}. */
public interface LayawayStore {

    long nextNumber(UUID businessId);

    record NewLayaway(
            UUID id,
            long number,
            UUID branchId,
            String firstNames,
            String paternalSurname,
            String maternalSurname,
            long totalCents,
            LocalDate dueOn,
            UUID createdBy) {}

    /** A held line, with the presentation it was agreed in so it can be sold the same way later. */
    record HeldLine(NewLine line, UUID presentationId) {}

    void insert(UUID businessId, NewLayaway layaway, List<HeldLine> lines);

    void insertPayment(UUID businessId, UUID paymentId, UUID layawayId, PaymentMethod method, long amountCents, UUID recordedBy);

    record Close(UUID layawayId, LayawayStatus kind, UUID saleId, String reason, long refundCents, PaymentMethod refundMethod, UUID recordedBy) {}

    void insertClose(UUID businessId, Close close);

    /** Held until the transaction ends, so two installments or a delivery and a cancellation never cross. */
    record Locked(UUID id, UUID branchId, UUID createdBy, long totalCents, long paidCents, boolean closed) {}

    Optional<Locked> lock(UUID businessId, UUID layawayId);

    /** What a layaway holds, to put it back on the shelf or sell it. */
    record Held(UUID productId, UUID variantId, UUID presentationId, long quantity, long baseQuantity, long unitPriceCents, long costCents, List<String> serials) {}

    List<Held> held(UUID businessId, UUID layawayId);

    Optional<LayawayView> find(UUID businessId, UUID layawayId, LocalDate today);

    /** Open ones first, the ones due soonest on top; then the closed ones, newest first. */
    List<LayawayRow> branchLayaways(UUID businessId, UUID branchId, LocalDate today);
}
