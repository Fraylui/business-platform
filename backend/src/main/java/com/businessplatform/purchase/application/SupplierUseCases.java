package com.businessplatform.purchase.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.purchase.application.port.PurchaseStore;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDetail;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierSummary;
import com.businessplatform.purchase.domain.SupplierRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Suppliers belong to the whole business. Whoever registers purchases adds and edits them; whoever sees purchases can read them. */
@Service
public class SupplierUseCases {

    private static final int SEARCH_LIMIT = 30;

    private final PurchaseStore store;

    public SupplierUseCases(PurchaseStore store) {
        this.store = store;
    }

    public List<SupplierSummary> search(AccessContext context, String text) {
        requireView(context);
        return store.searchSuppliers(context.businessId(), text == null ? "" : text, SEARCH_LIMIT);
    }

    public SupplierDetail detail(AccessContext context, UUID supplierId) {
        requireView(context);
        return store.findSupplier(context.businessId(), supplierId).orElseThrow(DomainException::notFound);
    }

    public UUID create(AccessContext context, SupplierDraft draft) {
        requireRegister(context);
        var clean = SupplierRules.validated(draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var id = store.insertSupplier(businessId, clean, context.personId()).orElseThrow(SupplierUseCases::documentTaken);
            store.recordEvent(businessId, context.personId(), "supplier.created", "supplier", id);
            return id;
        });
    }

    public void update(AccessContext context, UUID supplierId, int version, SupplierDraft draft) {
        requireRegister(context);
        var clean = SupplierRules.validated(draft);
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.lockSupplier(businessId, supplierId)) {
                throw DomainException.notFound();
            }
            var current = store.findSupplier(businessId, supplierId).orElseThrow(DomainException::notFound);
            if (current.version() != version) {
                throw new DomainException(Kind.CONFLICT, "SUPPLIER_CHANGED", "Alguien más cambió este proveedor. Ábrelo de nuevo.");
            }
            if (!store.updateSupplier(businessId, supplierId, clean)) {
                throw documentTaken();
            }
            store.recordEvent(businessId, context.personId(), "supplier.updated", "supplier", supplierId);
            return null;
        });
    }

    static void requireView(AccessContext context) {
        if (!context.has(Permission.PURCHASE_VIEW) && !context.has(Permission.PURCHASE_REGISTER)) {
            throw DomainException.forbidden();
        }
    }

    static void requireRegister(AccessContext context) {
        if (!context.has(Permission.PURCHASE_REGISTER)) {
            throw DomainException.forbidden();
        }
    }

    private static DomainException documentTaken() {
        return new DomainException(Kind.CONFLICT, "SUPPLIER_DOCUMENT_TAKEN", "Ya hay un proveedor con ese documento.");
    }
}
