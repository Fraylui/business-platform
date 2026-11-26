package com.businessplatform.inventory.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.ProductStore;
import com.businessplatform.inventory.application.port.ProductStore.BranchView;
import com.businessplatform.inventory.domain.InventoryModels.Attention;
import com.businessplatform.inventory.domain.InventoryModels.InventorySummary;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.PresentationView;
import com.businessplatform.inventory.domain.InventoryModels.ProductDetail;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductPage;
import com.businessplatform.inventory.domain.InventoryModels.ProductQuery;
import com.businessplatform.inventory.domain.InventoryModels.ProductSort;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InternalBarcode;
import com.businessplatform.inventory.domain.InventoryModels.VariantDraft;
import com.businessplatform.inventory.domain.ProductRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class ProductUseCases {

    private static final ZoneId PERU = ZoneId.of("America/Lima");

    private final ProductStore store;
    private final Clock clock;

    public ProductUseCases(ProductStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public UUID create(AccessContext context, ProductDraft draft) {
        var clean = ProductRules.validated(draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var productId = store.insert(businessId, clean);
            store.replaceVariants(businessId, productId, clean.variantAxes(), clean.variants());
            store.replacePresentations(businessId, productId, clean.presentations());
            clean.presentations().forEach(item ->
                    store.recordPriceChange(businessId, productId, item.name(), null, item.priceCents(), context.personId()));
            store.recordEvent(businessId, context.personId(), "product.created", productId);
            return productId;
        });
    }

    public void update(AccessContext context, UUID productId, int version, ProductDraft draft) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.lock(businessId, productId)) {
                throw DomainException.notFound();
            }
            var current = store.find(businessId, productId, new BranchView(true, java.util.Set.of())).orElseThrow(DomainException::notFound);
            if (current.version() != version) {
                throw new DomainException(Kind.CONFLICT, "PRODUCT_CHANGED", "Alguien más cambió este producto. Ábrelo de nuevo.");
            }
            var clean = ProductRules.validated(keepingVariants(draft, current));
            requireCompatibleHistory(current, clean);
            requireKnownItems(current, clean);
            for (var variant : current.variants()) {
                var kept = clean.variants().stream().anyMatch(item -> variant.id().equals(item.id()));
                if (!kept && store.variantHasHistory(businessId, variant.id())) {
                    throw new DomainException(Kind.CONFLICT, "VARIANT_HAS_HISTORY", "La variante %s ya tiene movimientos.".formatted(variant.name()));
                }
            }
            recordPriceChanges(context, current, clean);
            store.update(businessId, productId, clean);
            store.replaceVariants(businessId, productId, clean.variantAxes(), clean.variants());
            store.replacePresentations(businessId, productId, clean.presentations());
            store.recordEvent(businessId, context.personId(), "product.updated", productId);
            return null;
        });
    }

    /**
     * Gives a label code to every variant that has none, so the whole product can be labelled and scanned. A simple
     * product whose package already carries a code keeps it. Running it again changes nothing.
     */
    public int assignInternalBarcodes(AccessContext context, UUID productId) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (!store.lock(businessId, productId)) {
                throw DomainException.notFound();
            }
            var current = store.find(businessId, productId, new BranchView(true, java.util.Set.of())).orElseThrow(DomainException::notFound);
            if (current.kind() == com.businessplatform.inventory.domain.InventoryModels.ProductKind.SERVICE) {
                throw new DomainException(Kind.UNPROCESSABLE, "SERVICE_HAS_NO_LABEL", "Un servicio no lleva etiqueta.");
            }
            var single = current.variants().size() == 1;
            var packaged = current.presentations().stream().anyMatch(item -> item.barcode() != null);
            var assigned = 0;
            for (var variant : current.variants()) {
                if (variant.barcode() != null || (single && packaged)) {
                    continue;
                }
                // A factory code in the same range is possible but rare: skip it and take the next number.
                while (!store.addVariantBarcodeIfFree(businessId, InternalBarcode.ean13(store.nextInternalBarcodeNumber(businessId)), productId, variant.id())) {
                    // try the next number
                }
                assigned++;
            }
            if (assigned > 0) {
                store.touch(businessId, productId);
                store.recordEvent(businessId, context.personId(), "product.barcodes-assigned", productId);
            }
            return assigned;
        });
    }

    public void archive(AccessContext context, UUID productId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.lock(businessId, productId)) {
                throw DomainException.notFound();
            }
            var product = store.find(businessId, productId, new BranchView(true, java.util.Set.of())).orElseThrow(DomainException::notFound);
            if (product.stock() > 0) {
                throw new DomainException(Kind.CONFLICT, "PRODUCT_HAS_STOCK", "Este producto todavía tiene stock. Retíralo antes de archivarlo.");
            }
            store.changeStatus(businessId, productId, ProductStatus.ARCHIVED);
            store.recordEvent(businessId, context.personId(), "product.archived", productId);
            return null;
        });
    }

    public void restore(AccessContext context, UUID productId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.lock(businessId, productId)) {
                throw DomainException.notFound();
            }
            store.changeStatus(businessId, productId, ProductStatus.ACTIVE);
            store.recordEvent(businessId, context.personId(), "product.restored", productId);
            return null;
        });
    }

    public ProductDetail detail(AccessContext context, UUID productId) {
        return detail(context, productId, null);
    }

    /** With {@code branchId}, only that branch's stock, lots and serials; it must be one the person can see. */
    public ProductDetail detail(AccessContext context, UUID productId, UUID branchId) {
        var visible = branchesOf(context);
        if (branchId != null && !visible.all() && !visible.branchIds().contains(branchId)) {
            throw DomainException.notFound();
        }
        var branches = branchId == null ? visible : new BranchView(false, java.util.Set.of(branchId));
        var product = store.find(context.businessId(), productId, branches).orElseThrow(DomainException::notFound);
        return context.has(Permission.COST_VIEW) ? product : withoutValue(product);
    }

    public ProductPage search(AccessContext context, ProductQuery query) {
        var expiringBy = today().plusDays(store.expiryAlertDays(context.businessId()));
        var normalized = new ProductQuery(
                query.search() == null ? "" : ProductRules.searchText(query.search(), null),
                Objects.requireNonNullElse(query.status(), ProductStatus.ACTIVE),
                Objects.requireNonNullElse(query.attention(), Attention.ALL),
                Objects.requireNonNullElse(query.sort(), ProductSort.NAME),
                query.cursor(),
                Math.clamp(query.limit(), 1, 100));
        return store.search(context.businessId(), normalized, branchesOf(context), expiringBy, context.has(Permission.COST_VIEW));
    }

    public InventorySummary summary(AccessContext context) {
        return store.summary(context.businessId(), branchesOf(context), today(), context.has(Permission.COST_VIEW));
    }

    public List<String> lines(AccessContext context) {
        return store.lines(context.businessId());
    }

    public void changeExpiryAlertDays(AccessContext context, int days) {
        store.changeExpiryAlertDays(context.businessId(), days);
    }

    static BranchView branchesOf(AccessContext context) {
        return new BranchView(context.allBranches(), context.branchIds());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(PERU));
    }

    /** An edit that does not mention variants leaves them as they are. */
    private static ProductDraft keepingVariants(ProductDraft draft, ProductDetail current) {
        if (draft.variants() != null && !draft.variants().isEmpty()) {
            return draft;
        }
        var variants = current.variants().stream().map(item -> new VariantDraft(item.id(), item.name(), item.barcode(), item.values())).toList();
        return new ProductDraft(
                draft.kind(), draft.name(), draft.brand(), draft.lineName(), draft.unit(), draft.tracking(), draft.serialKind(), draft.minimumStock(),
                draft.warrantyMonths(), draft.compatibility(), draft.requiresPrescription(), draft.controlled(), variants, draft.presentations(),
                current.variantAxes());
    }

    /** What the ledger already recorded cannot change meaning afterwards. */
    private static void requireCompatibleHistory(ProductDetail current, ProductDraft draft) {
        var same = current.kind() == draft.kind()
                && current.unit() == draft.unit()
                && current.tracking() == draft.tracking()
                && current.serialKind() == draft.serialKind();
        if (current.hasMovements() && !same) {
            throw new DomainException(Kind.CONFLICT, "PRODUCT_HAS_HISTORY", "Este producto ya tiene movimientos: no se puede cambiar cómo se controla.");
        }
    }

    private static void requireKnownItems(ProductDetail current, ProductDraft draft) {
        var variantIds = current.variants().stream().map(item -> item.id()).collect(Collectors.toSet());
        var presentationIds = current.presentations().stream().map(PresentationView::id).collect(Collectors.toSet());
        var unknownVariant = draft.variants().stream().map(VariantDraft::id).anyMatch(id -> id != null && !variantIds.contains(id));
        var unknownPresentation = draft.presentations().stream().map(PresentationDraft::id).anyMatch(id -> id != null && !presentationIds.contains(id));
        if (unknownVariant || unknownPresentation) {
            throw DomainException.notFound();
        }
    }

    private void recordPriceChanges(AccessContext context, ProductDetail current, ProductDraft draft) {
        var previous = current.presentations().stream().collect(Collectors.toMap(PresentationView::id, Function.identity()));
        for (var item : draft.presentations()) {
            var before = item.id() == null ? null : previous.get(item.id());
            if (before != null && before.priceCents() == item.priceCents()) {
                continue;
            }
            if (!context.has(Permission.PRICE_CHANGE)) {
                throw DomainException.forbidden();
            }
            store.recordPriceChange(
                    context.businessId(), current.id(), item.name(), before == null ? null : before.priceCents(), item.priceCents(), context.personId());
        }
    }

    private static ProductDetail withoutValue(ProductDetail product) {
        return new ProductDetail(
                product.id(), product.version(), product.kind(), product.name(), product.brand(), product.lineName(), product.unit(), product.tracking(),
                product.serialKind(), product.status(), product.minimumStock(), product.warrantyMonths(), product.compatibility(),
                product.requiresPrescription(), product.controlled(), product.hasMovements(), product.stock(), null, product.variants(), product.presentations(),
                product.lots(), product.serials(), product.variantAxes(), product.inTransit());
    }
}
