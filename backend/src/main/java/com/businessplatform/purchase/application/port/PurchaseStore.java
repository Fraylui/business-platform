package com.businessplatform.purchase.application.port;

import com.businessplatform.purchase.domain.SupplierModels.SupplierDetail;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierSummary;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface PurchaseStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Empty when another supplier already has that document. */
    Optional<UUID> insertSupplier(UUID businessId, SupplierDraft draft, UUID createdBy);

    /** False when another supplier already has that document. */
    boolean updateSupplier(UUID businessId, UUID supplierId, SupplierDraft draft);

    /** Holds the supplier until the transaction ends. */
    boolean lockSupplier(UUID businessId, UUID supplierId);

    Optional<SupplierDetail> findSupplier(UUID businessId, UUID supplierId);

    /** Every word must appear in a name, the phone or the document, without accents or capital letters. */
    List<SupplierSummary> searchSuppliers(UUID businessId, String text, int limit);

    void recordEvent(UUID businessId, UUID actorId, String action, String targetType, UUID targetId);
}
