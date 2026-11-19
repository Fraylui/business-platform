package com.businessplatform.purchase.adapter.in;

import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.purchase.application.PurchaseUseCases;
import com.businessplatform.purchase.domain.PurchaseModels.DocumentDraft;
import com.businessplatform.purchase.domain.PurchaseModels.DocumentType;
import com.businessplatform.purchase.domain.PurchaseModels.LineDraft;
import com.businessplatform.purchase.domain.PurchaseModels.Payable;
import com.businessplatform.purchase.domain.PurchaseModels.PurchasePaymentDraft;
import com.businessplatform.purchase.domain.PurchaseModels.SupplierPaymentResult;
import com.businessplatform.purchase.domain.PurchaseModels.PriceChangeDraft;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseDetail;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseDraft;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseSettings;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseSummary;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class PurchaseController {

    private static final long MAX_CENTS = 100_000_000_000L;

    private final BusinessAccess access;
    private final PurchaseUseCases purchases;
    private final IdempotencyGuard idempotency;

    PurchaseController(BusinessAccess access, PurchaseUseCases purchases, IdempotencyGuard idempotency) {
        this.access = access;
        this.purchases = purchases;
        this.idempotency = idempotency;
    }

    record PurchaseDocumentRequest(DocumentType type, @Size(max = 8) String series, @Size(max = 12) String number) {}

    record PurchaseLineRequest(
            @NotNull UUID productId,
            UUID variantId,
            @NotNull UUID presentationId,
            @Positive @Max(1_000_000_000L) long quantity,
            @PositiveOrZero @Max(MAX_CENTS) long totalCents,
            @Size(max = 40) String lotCode,
            LocalDate expiresOn,
            @Size(max = 500) List<@NotBlank @Size(max = 60) String> serials) {}

    record PurchasePaymentRequest(@NotNull Method method, @PositiveOrZero @Max(MAX_CENTS) long amountCents, Boolean fromRegister, @Size(max = 200) String note) {

        PurchasePaymentDraft toDraft() {
            return new PurchasePaymentDraft(method, amountCents, Boolean.TRUE.equals(fromRegister), note);
        }
    }

    record PurchasePriceChangeRequest(@NotNull UUID productId, @NotNull UUID presentationId, @PositiveOrZero long seenPriceCents, @PositiveOrZero @Max(MAX_CENTS) long newPriceCents) {}

    record PurchaseRequest(
            @NotNull UUID branchId,
            UUID supplierId,
            LocalDate purchasedOn,
            @Valid PurchaseDocumentRequest document,
            @NotEmpty @Size(max = 200) List<@Valid PurchaseLineRequest> lines,
            @Valid PurchasePaymentRequest payment,
            LocalDate dueOn,
            @Size(max = 200) String note,
            @Size(max = 200) List<@Valid PurchasePriceChangeRequest> priceChanges) {

        PurchaseDraft toDraft() {
            return new PurchaseDraft(
                    branchId,
                    supplierId,
                    purchasedOn,
                    document == null ? null : new DocumentDraft(document.type(), document.series(), document.number()),
                    lines.stream()
                            .map(line -> new LineDraft(
                                    line.productId(), line.variantId(), line.presentationId(), line.quantity(), line.totalCents(), line.lotCode(), line.expiresOn(),
                                    line.serials()))
                            .toList(),
                    payment == null ? null : payment.toDraft(),
                    dueOn,
                    note,
                    priceChanges == null
                            ? List.of()
                            : priceChanges.stream()
                                    .map(change -> new PriceChangeDraft(change.productId(), change.presentationId(), change.seenPriceCents(), change.newPriceCents()))
                                    .toList());
        }
    }

    record SupplierPaymentRequest(
            @NotNull UUID branchId, @NotNull Method method, @Positive @Max(MAX_CENTS) long amountCents, Boolean fromRegister, @Size(max = 200) String note) {}

    @PostMapping("/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    PurchaseDetail register(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody PurchaseRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "purchase.register", request, PurchaseDetail.class,
                () -> purchases.register(context, request.toDraft()));
    }

    @GetMapping("/purchases/{purchaseId}")
    PurchaseDetail detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID purchaseId) {
        return purchases.detail(access.enter(person, businessId), purchaseId);
    }

    @GetMapping("/branches/{branchId}/purchases")
    List<PurchaseSummary> branchPurchases(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return purchases.branchPurchases(access.enter(person, businessId), branchId);
    }

    @PostMapping("/purchases/{purchaseId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    SupplierPaymentResult pay(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID purchaseId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody SupplierPaymentRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "purchase.pay", request, SupplierPaymentResult.class,
                () -> purchases.payLater(context, purchaseId, request.branchId(),
                        new PurchasePaymentDraft(request.method(), request.amountCents(), Boolean.TRUE.equals(request.fromRegister()), request.note())));
    }

    @GetMapping("/purchase-payables")
    List<Payable> payables(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return purchases.payables(access.enter(person, businessId));
    }

    @GetMapping("/purchase-settings")
    PurchaseSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return purchases.settings(access.enter(person, businessId));
    }

    @PutMapping("/purchase-settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeSettings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody PurchaseSettings request) {
        purchases.changeSettings(access.enter(person, businessId), request);
    }

    private static String requireKey(String key) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        return key;
    }
}
