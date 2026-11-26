package com.businessplatform.inventory.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.inventory.application.ProductAlternativeUseCases;
import com.businessplatform.inventory.application.ProductImportUseCases;
import com.businessplatform.inventory.application.ProductUseCases;
import com.businessplatform.inventory.application.StockUseCases;
import com.businessplatform.inventory.application.port.ProductAlternativeStore.ChosenAlternative;
import com.businessplatform.inventory.domain.InventoryModels.Attention;
import com.businessplatform.inventory.domain.InventoryModels.InventorySummary;
import com.businessplatform.inventory.domain.InventoryModels.MovementPage;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductDetail;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.ProductPage;
import com.businessplatform.inventory.domain.InventoryModels.ProductQuery;
import com.businessplatform.inventory.domain.InventoryModels.ProductSort;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.StockAction;
import com.businessplatform.inventory.domain.InventoryModels.StockRequest;
import com.businessplatform.inventory.domain.InventoryModels.StockResult;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.InventoryModels.VariantDraft;
import com.businessplatform.inventory.domain.ProductImport;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class InventoryController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final BusinessAccess access;
    private final ProductUseCases products;
    private final StockUseCases stock;
    private final ProductAlternativeUseCases alternatives;
    private final IdempotencyGuard idempotency;
    private final ProductImportUseCases imports;

    InventoryController(
            BusinessAccess access,
            ProductUseCases products,
            StockUseCases stock,
            ProductAlternativeUseCases alternatives,
            IdempotencyGuard idempotency,
            ProductImportUseCases imports) {
        this.imports = imports;
        this.access = access;
        this.products = products;
        this.stock = stock;
        this.alternatives = alternatives;
        this.idempotency = idempotency;
    }

    /** The sheet a business filled in Excel and saved as CSV, as text. */
    record ImportPreviewRequest(UUID branchId, @NotNull @Size(max = ProductImport.MAX_CHARACTERS) String content) {}

    record ImportRequest(@NotNull UUID branchId, @NotNull @Size(max = ProductImport.MAX_CHARACTERS) String content) {}

    @PostMapping("/product-imports/preview")
    ProductImportUseCases.ImportPreview previewImport(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody ImportPreviewRequest request) {
        return imports.preview(access.require(person, businessId, Permission.PRODUCT_MANAGE), request.branchId(), request.content());
    }

    @PostMapping("/product-imports")
    @ResponseStatus(HttpStatus.CREATED)
    ProductImportUseCases.ImportResult importProducts(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = IDEMPOTENCY_HEADER, required = false) String key,
            @Valid @RequestBody ImportRequest request) {
        var context = access.require(person, businessId, Permission.PRODUCT_MANAGE);
        return idempotency.run(businessId, person.personId(), requireKey(key), "inventory.import-products", request, ProductImportUseCases.ImportResult.class,
                () -> imports.importProducts(context, request.branchId(), request.content()));
    }

    record AlternativesRequest(@NotNull @Size(max = 20) List<@NotNull UUID> productIds) {}

    @GetMapping("/products/{productId}/alternatives")
    List<ChosenAlternative> alternatives(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return alternatives.alternativesOf(access.enter(person, businessId), productId);
    }

    @PutMapping("/products/{productId}/alternatives")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeAlternatives(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID productId,
            @Valid @RequestBody AlternativesRequest request) {
        alternatives.replace(access.require(person, businessId, Permission.PRODUCT_MANAGE), productId, request.productIds());
    }

    /** With axes, the name is made from the values; without them, the name is required. */
    record VariantRequest(UUID id, @Size(max = 60) String name, @Size(max = 32) String barcode, @Size(max = 2) List<@NotBlank @Size(max = 30) String> values) {}

    record PresentationRequest(
            UUID id,
            @NotBlank @Size(max = 60) String name,
            @Positive long factor,
            @PositiveOrZero long priceCents,
            @Size(max = 32) String barcode) {}

    record ProductRequest(
            @NotNull ProductKind kind,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 60) String brand,
            @Size(max = 60) String lineName,
            @NotNull StockUnit unit,
            @NotNull Tracking tracking,
            SerialKind serialKind,
            @PositiveOrZero Long minimumStock,
            Integer warrantyMonths,
            @Size(max = 200) String compatibility,
            Boolean requiresPrescription,
            Boolean controlled,
            @Size(max = 150) List<@Valid VariantRequest> variants,
            @NotEmpty @Size(max = 20) List<@Valid PresentationRequest> presentations,
            @Size(max = 2) List<@NotBlank @Size(max = 30) String> variantAxes) {

        ProductDraft toDraft() {
            var variantDrafts = variants == null
                    ? List.<VariantDraft>of()
                    : variants.stream().map(item -> new VariantDraft(item.id(), item.name(), item.barcode(), item.values())).toList();
            var presentationDrafts = presentations.stream()
                    .map(item -> new PresentationDraft(item.id(), item.name(), item.factor(), item.priceCents(), item.barcode()))
                    .toList();
            return new ProductDraft(
                    kind, name, brand, lineName, unit, tracking, serialKind, minimumStock == null ? 0 : minimumStock, warrantyMonths, compatibility,
                    Boolean.TRUE.equals(requiresPrescription),
                    Boolean.TRUE.equals(controlled),
                    variantDrafts, presentationDrafts, variantAxes);
        }
    }

    record ProductUpdateRequest(@Positive int version, @NotNull @Valid ProductRequest product) {}

    record CreatedProduct(UUID id) {}

    record StockMovementRequest(
            @NotNull UUID productId,
            UUID variantId,
            @NotNull UUID branchId,
            @NotNull StockAction action,
            @PositiveOrZero long quantity,
            @PositiveOrZero Long totalCostCents,
            @Size(max = 60) String lotCode,
            LocalDate expiresOn,
            @Size(max = 500) List<@NotBlank @Size(max = 60) String> serials,
            @Size(max = 200) String note) {}

    record InventorySettingsRequest(@Min(1) @Max(1095) int expiryAlertDays) {}

    @GetMapping("/inventory/summary")
    InventorySummary summary(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return products.summary(access.enter(person, businessId));
    }

    @PutMapping("/inventory/settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeSettings(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @Valid @RequestBody InventorySettingsRequest request) {
        products.changeExpiryAlertDays(access.require(person, businessId, Permission.BUSINESS_CONFIGURE), request.expiryAlertDays());
    }

    @GetMapping("/product-lines")
    List<String> lines(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return products.lines(access.enter(person, businessId));
    }

    @GetMapping("/products")
    ProductPage search(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(required = false) Attention attention,
            @RequestParam(required = false) ProductSort sort,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        return products.search(access.enter(person, businessId), new ProductQuery(search, status, attention, sort, cursor, limit));
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedProduct create(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = IDEMPOTENCY_HEADER, required = false) String key,
            @Valid @RequestBody ProductRequest request) {
        var context = access.require(person, businessId, Permission.PRODUCT_MANAGE);
        return idempotency.run(businessId, person.personId(), requireKey(key), "inventory.create-product", request, CreatedProduct.class,
                () -> new CreatedProduct(products.create(context, request.toDraft())));
    }

    @GetMapping("/products/{productId}")
    ProductDetail detail(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId,
            @RequestParam(required = false) UUID branchId) {
        return products.detail(access.enter(person, businessId), productId, branchId);
    }

    @PutMapping("/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID productId,
            @Valid @RequestBody ProductUpdateRequest request) {
        products.update(access.require(person, businessId, Permission.PRODUCT_MANAGE), productId, request.version(), request.product().toDraft());
    }

    /** Codes for the labels: every variant without one gets an in-store EAN-13. */
    @PostMapping("/products/{productId}/barcodes")
    AssignedBarcodes assignBarcodes(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return new AssignedBarcodes(products.assignInternalBarcodes(access.require(person, businessId, Permission.PRODUCT_MANAGE), productId));
    }

    record AssignedBarcodes(int assigned) {}

    @PostMapping("/products/{productId}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        products.archive(access.require(person, businessId, Permission.PRODUCT_MANAGE), productId);
    }

    @PostMapping("/products/{productId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void restore(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        products.restore(access.require(person, businessId, Permission.PRODUCT_MANAGE), productId);
    }

    @GetMapping("/products/{productId}/movements")
    MovementPage movements(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID productId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "30") int limit) {
        return stock.movements(access.enter(person, businessId), productId, cursor, limit);
    }

    @PostMapping("/stock-movements")
    @ResponseStatus(HttpStatus.CREATED)
    StockResult recordMovement(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = IDEMPOTENCY_HEADER, required = false) String key,
            @Valid @RequestBody StockMovementRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "inventory.record-movement", request, StockResult.class,
                () -> stock.record(context, new StockRequest(
                        request.productId(), request.variantId(), request.branchId(), request.action(), request.quantity(), request.totalCostCents(),
                        request.lotCode(), request.expiresOn(), request.serials(), request.note())));
    }

    /** A retry after a lost connection must never create stock twice. */
    private static String requireKey(String key) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        return key;
    }
}
