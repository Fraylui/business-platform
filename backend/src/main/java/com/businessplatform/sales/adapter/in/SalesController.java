package com.businessplatform.sales.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.inventory.SaleCatalog;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.application.SaleReturnUseCases;
import com.businessplatform.sales.application.SaleUseCases;
import com.businessplatform.sales.domain.QuoteRules;
import com.businessplatform.sales.domain.SaleModels.CatalogFilter;
import com.businessplatform.sales.domain.SaleModels.CreditRequest;
import com.businessplatform.sales.domain.SaleModels.DaySales;
import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleModels.MiscItem;
import com.businessplatform.sales.domain.SaleModels.OfflineOrigin;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.sales.domain.SaleModels.ReturnDestination;
import com.businessplatform.sales.domain.SaleModels.ReturnLineRequest;
import com.businessplatform.sales.domain.SaleModels.ReturnRequest;
import com.businessplatform.sales.domain.SaleModels.ReturnView;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.einvoice.ElectronicReceipts;
import com.businessplatform.sales.domain.SaleModels.ReceiptChoice;
import com.businessplatform.sales.domain.SaleModels.SaleRequest;
import com.businessplatform.sales.domain.SaleModels.SaleSettings;
import com.businessplatform.sales.domain.SaleModels.ShortageView;
import com.businessplatform.sales.domain.SaleModels.UnregisteredItem;
import com.businessplatform.sales.domain.SaleModels.WalletPending;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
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
class SalesController {

    private final BusinessAccess access;
    private final SaleUseCases sales;
    private final SaleReturnUseCases returns;
    private final IdempotencyGuard idempotency;

    SalesController(BusinessAccess access, SaleUseCases sales, SaleReturnUseCases returns, IdempotencyGuard idempotency) {
        this.access = access;
        this.sales = sales;
        this.returns = returns;
        this.idempotency = idempotency;
    }

    record VoidRequest(@NotBlank @Size(max = 200) String reason) {}

    record SaleReturnLineRequest(
            @NotNull UUID saleLineId,
            @Positive @Max(1_000_000_000L) long quantity,
            @NotNull ReturnDestination destination,
            @Size(max = 200) List<@NotBlank @Size(max = 60) String> serials) {}

    record SaleRefundRequest(@NotNull PaymentMethod method) {}

    record SaleReturnRequest(@NotBlank @Size(max = 200) String reason, @NotEmpty @Size(max = 200) List<@Valid SaleReturnLineRequest> lines, @Valid SaleRefundRequest refund) {

        ReturnRequest toRequest() {
            return new ReturnRequest(
                    reason,
                    lines.stream().map(line -> new ReturnLineRequest(line.saleLineId(), line.quantity(), line.destination(), line.serials())).toList(),
                    refund == null ? null : refund.method());
        }
    }

    /** Something the business sells but has not registered yet. */
    record MiscItemRequest(@NotBlank @Size(max = 80) String name, @Positive @Max(100_000_000L) long priceCents) {}

    /** Either a registered product, with its presentation, or a miscellaneous item. */
    record SaleLineRequest(
            UUID productId,
            UUID variantId,
            UUID presentationId,
            @Positive @Max(1_000_000_000L) long quantity,
            @PositiveOrZero Long seenPriceCents,
            @PositiveOrZero Long unitPriceCents,
            @Size(max = 200) List<@NotBlank @Size(max = 60) String> serials,
            Boolean prescriptionVerified,
            UUID attendedBy,
            @Valid MiscItemRequest misc) {

        LineRequest toLine() {
            return new LineRequest(
                    productId, variantId, presentationId, quantity, seenPriceCents, unitPriceCents, serials, Boolean.TRUE.equals(prescriptionVerified), attendedBy,
                    misc == null ? null : new MiscItem(misc.name(), misc.priceCents()));
        }
    }

    /** Without {@code customerId}, the customer the sale is for owes it. */
    record SaleCreditRequest(UUID customerId, @Positive @Max(100_000_000_000L) long amountCents) {}

    record SalePaymentRequest(@NotNull PaymentMethod method, @PositiveOrZero Long tenderedCents, Boolean walletConfirmed) {}

    /** {@code allowOfflineSale} left out keeps the current choice, so older screens never turn it off by accident. */
    /** {@code quoteValidDays} left out keeps the current number of days. */
    record SaleSettingsRequest(
            boolean allowSaleWithoutStock, @NotNull PaymentMethod defaultPaymentMethod, Boolean allowOfflineSale,
            @Min(QuoteRules.MIN_VALID_DAYS) @Max(QuoteRules.MAX_VALID_DAYS) Integer quoteValidDays) {}

    /** Set only by a device that sold while it had no internet. */
    record OfflineRequest(@NotNull @Pattern(regexp = "[A-Z0-9-]{4,40}") String ref, @NotNull Instant soldAt) {}

    /** Without a product, the item is marked as one that will not be registered. */
    record UnregisteredResolutionRequest(UUID productId) {}

    record WalletReviewRequest(boolean received, @Size(max = 200) String note) {}

    record NewSaleRequest(
            @NotNull UUID branchId,
            @NotEmpty @Size(max = 200) List<@Valid SaleLineRequest> lines,
            @NotNull @Valid SalePaymentRequest payment,
            @Valid SaleCreditRequest credit,
            @Valid OfflineRequest offline,
            @Valid ReceiptRequest receipt,
            UUID customerId,
            UUID quoteId) {

        NewSaleRequest withoutOffline() {
            return new NewSaleRequest(branchId, lines, payment, credit, null, receipt, customerId, quoteId);
        }

        SaleRequest toSale() {
            return new SaleRequest(
                    branchId,
                    lines.stream().map(SaleLineRequest::toLine).toList(),
                    new SalePayment(payment.method(), payment.tenderedCents(), Boolean.TRUE.equals(payment.walletConfirmed())),
                    credit == null ? null : new CreditRequest(credit.customerId(), credit.amountCents()),
                    offline == null ? null : new OfflineOrigin(offline.ref(), offline.soldAt()),
                    receipt == null ? null : new ReceiptChoice(receipt.kind(), receipt.buyer() == null ? null
                            : new ElectronicReceipts.Buyer(receipt.buyer().documentType(), receipt.buyer().documentNumber(), receipt.buyer().name()),
                            receipt.customerId()),
                    customerId,
                    quoteId);
        }
    }

    record ReceiptBuyerRequest(@NotNull @Pattern(regexp = "NONE|DNI|RUC|FOREIGNER_CARD|PASSPORT") String documentType,
                               @Size(max = 15) String documentNumber, @Size(max = 200) String name) {}

    /** Asked only when the business has electronic invoicing; otherwise the sale gives the internal ticket. */
    /** The buyer is a customer of the list ({@code customerId}) or typed at the counter ({@code buyer}). */
    record ReceiptRequest(@NotNull ElectronicReceipts.Kind kind, @Valid ReceiptBuyerRequest buyer, UUID customerId) {}

    @PostMapping("/sales")
    @ResponseStatus(HttpStatus.CREATED)
    SaleDetail sell(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody NewSaleRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        // A sale first tried online and then kept on the device carries the same key and the same sale: only the offline
        // block differs, so it is left out of the comparison and a sale already recorded is simply returned.
        return idempotency.run(
                businessId, person.personId(), key, "sales.sell", request.withoutOffline(), SaleDetail.class, () -> sales.sell(context, request.toSale()));
    }

    @GetMapping("/sales/{saleId}")
    SaleDetail detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID saleId) {
        return sales.detail(access.enter(person, businessId), saleId);
    }

    @GetMapping("/branches/{branchId}/sale-catalog/snapshot")
    List<SaleCatalog.Item> catalogSnapshot(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return sales.catalogSnapshot(access.enter(person, businessId), branchId);
    }

    @GetMapping("/branches/{branchId}/sale-catalog")
    SaleUseCases.CatalogPage catalog(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam(required = false) @Size(max = 80) String search,
            @RequestParam(required = false) @Size(max = 60) String line,
            @RequestParam(required = false) @Size(max = 60) String brand,
            @RequestParam(defaultValue = "false") boolean everything) {
        return sales.catalog(access.enter(person, businessId), new CatalogFilter(branchId, search, line, brand, everything));
    }

    @GetMapping("/sale-settings")
    SaleSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return sales.settings(access.enter(person, businessId));
    }

    @PutMapping("/sale-settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeSettings(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody SaleSettingsRequest request) {
        var context = access.require(person, businessId, Permission.BUSINESS_CONFIGURE);
        var current = sales.settings(context);
        var offline = request.allowOfflineSale() == null ? current.allowOfflineSale() : request.allowOfflineSale();
        var quoteDays = request.quoteValidDays() == null ? current.quoteValidDays() : request.quoteValidDays();
        sales.changeSettings(context, new SaleSettings(request.allowSaleWithoutStock(), request.defaultPaymentMethod(), offline, quoteDays));
    }

    @GetMapping("/branches/{branchId}/wallet-reviews")
    List<WalletPending> walletsPending(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return sales.walletsPending(access.enter(person, businessId), branchId);
    }

    @PostMapping("/sales/{saleId}/wallet-review")
    SaleDetail reviewWallet(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID saleId,
            @Valid @RequestBody WalletReviewRequest request) {
        return sales.reviewWallet(access.enter(person, businessId), saleId, request.received(), request.note());
    }

    @GetMapping("/branches/{branchId}/unregistered-items")
    List<UnregisteredItem> unregisteredItems(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return sales.unregisteredItems(access.enter(person, businessId), branchId);
    }

    @PostMapping("/unregistered-items/{lineId}/resolution")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolveUnregistered(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID lineId,
            @Valid @RequestBody UnregisteredResolutionRequest request) {
        sales.resolveUnregistered(access.enter(person, businessId), lineId, request.productId());
    }

    @GetMapping("/branches/{branchId}/sales")
    DaySales daySales(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam(required = false) LocalDate day) {
        return sales.daySales(access.enter(person, businessId), branchId, day);
    }

    @GetMapping("/branches/{branchId}/sale-shortages")
    List<ShortageView> pendingShortages(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return sales.pendingShortages(access.enter(person, businessId), branchId);
    }

    @PostMapping("/sale-shortages/{shortageId}/resolution")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reviewShortage(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID shortageId) {
        sales.reviewShortage(access.enter(person, businessId), shortageId);
    }

    @PostMapping("/sales/{saleId}/void")
    @ResponseStatus(HttpStatus.CREATED)
    ReturnView voidSale(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID saleId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody VoidRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "sales.void", request, ReturnView.class, () -> returns.voidSale(context, saleId, request.reason()));
    }

    @PostMapping("/sales/{saleId}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    ReturnView returnLines(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID saleId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody SaleReturnRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "sales.return", request, ReturnView.class, () -> returns.returnLines(context, saleId, request.toRequest()));
    }
}
