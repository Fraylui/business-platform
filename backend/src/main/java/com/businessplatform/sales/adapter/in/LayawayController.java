package com.businessplatform.sales.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.adapter.in.SalesController.SaleLineRequest;
import com.businessplatform.sales.application.LayawayUseCases;
import com.businessplatform.sales.domain.LayawayModels.CancelRequest;
import com.businessplatform.sales.domain.LayawayModels.LayawayCustomer;
import com.businessplatform.sales.domain.LayawayModels.LayawayPayment;
import com.businessplatform.sales.domain.LayawayModels.LayawayRequest;
import com.businessplatform.sales.domain.LayawayModels.LayawayRow;
import com.businessplatform.sales.domain.LayawayModels.LayawayView;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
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
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class LayawayController {

    private final BusinessAccess access;
    private final LayawayUseCases layaways;
    private final IdempotencyGuard idempotency;

    LayawayController(BusinessAccess access, LayawayUseCases layaways, IdempotencyGuard idempotency) {
        this.access = access;
        this.layaways = layaways;
        this.idempotency = idempotency;
    }

    record LayawayCustomerRequest(@Size(max = 80) String firstNames, @Size(max = 60) String paternalSurname, @Size(max = 60) String maternalSurname) {}

    record LayawayPaymentRequest(@NotNull PaymentMethod method, @Positive @Max(100_000_000_000L) long amountCents) {

        LayawayPayment toPayment() {
            return new LayawayPayment(method, amountCents);
        }
    }

    record NewLayawayRequest(
            @NotNull UUID branchId,
            @NotNull @Valid LayawayCustomerRequest customer,
            @NotNull LocalDate dueOn,
            @NotEmpty @Size(max = 100) List<@Valid SaleLineRequest> lines,
            @NotNull @Valid LayawayPaymentRequest payment) {

        LayawayRequest toRequest() {
            return new LayawayRequest(
                    branchId,
                    new LayawayCustomer(customer.firstNames(), customer.paternalSurname(), customer.maternalSurname()),
                    dueOn,
                    lines.stream().map(SaleLineRequest::toLine).toList(),
                    payment.toPayment());
        }
    }

    record LayawayCancelRequest(@NotBlank @Size(max = 200) String reason, @PositiveOrZero Long refundCents, PaymentMethod refundMethod) {}

    @PostMapping("/layaways")
    @ResponseStatus(HttpStatus.CREATED)
    LayawayView create(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody NewLayawayRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "layaways.create", request, () -> layaways.create(context, request.toRequest()));
    }

    @GetMapping("/branches/{branchId}/layaways")
    List<LayawayRow> branchLayaways(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return layaways.branchLayaways(access.enter(person, businessId), branchId);
    }

    @GetMapping("/layaways/{layawayId}")
    LayawayView detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID layawayId) {
        return layaways.detail(access.enter(person, businessId), layawayId);
    }

    @PostMapping("/layaways/{layawayId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    LayawayView pay(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID layawayId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody LayawayPaymentRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "layaways.pay." + layawayId, request, () -> layaways.pay(context, layawayId, request.toPayment()));
    }

    @PostMapping("/layaways/{layawayId}/delivery")
    @ResponseStatus(HttpStatus.CREATED)
    LayawayView deliver(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID layawayId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "layaways.deliver." + layawayId, layawayId, () -> layaways.deliver(context, layawayId));
    }

    @PostMapping("/layaways/{layawayId}/cancellation")
    @ResponseStatus(HttpStatus.CREATED)
    LayawayView cancel(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID layawayId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody LayawayCancelRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "layaways.cancel." + layawayId, request,
                () -> layaways.cancel(context, layawayId, new CancelRequest(request.reason(), request.refundCents(), request.refundMethod())));
    }

    private LayawayView once(AuthenticatedPerson person, UUID businessId, String key, String operation, Object request, Supplier<LayawayView> work) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        return idempotency.run(businessId, person.personId(), key, operation, request, LayawayView.class, work);
    }
}
