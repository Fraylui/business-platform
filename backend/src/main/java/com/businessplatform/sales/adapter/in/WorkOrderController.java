package com.businessplatform.sales.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.adapter.in.SalesController.SaleLineRequest;
import com.businessplatform.sales.adapter.in.SalesController.SalePaymentRequest;
import com.businessplatform.sales.application.WorkOrderUseCases;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.sales.domain.WorkOrderModels.ApprovalMethod;
import com.businessplatform.sales.domain.WorkOrderModels.ItemDecision;
import com.businessplatform.sales.domain.WorkOrderModels.ReceivedItem;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderCustomer;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderRequest;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderRow;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderSettings;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderStatus;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderView;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class WorkOrderController {

    private final BusinessAccess access;
    private final WorkOrderUseCases orders;
    private final IdempotencyGuard idempotency;

    WorkOrderController(BusinessAccess access, WorkOrderUseCases orders, IdempotencyGuard idempotency) {
        this.access = access;
        this.orders = orders;
        this.idempotency = idempotency;
    }

    record WorkOrderCustomerRequest(@Size(max = 80) String firstNames, @Size(max = 60) String paternalSurname, @Size(max = 60) String maternalSurname, @Size(max = 20) String phone) {}

    record ReceivedItemRequest(
            @Size(max = 120) String description,
            @Size(max = 20) String plate,
            @Size(max = 60) String brand,
            @Size(max = 60) String model,
            @PositiveOrZero @Max(10_000_000) Integer mileage,
            @Size(max = 60) String serial,
            @Size(max = 500) String condition,
            @Size(max = 300) String accessories) {}

    record NewWorkOrderRequest(
            @NotNull UUID branchId,
            @NotNull @Valid WorkOrderCustomerRequest customer,
            @NotNull @Valid ReceivedItemRequest item,
            @Size(max = 500) String problem,
            LocalDate promisedOn) {

        WorkOrderRequest toRequest() {
            return new WorkOrderRequest(
                    branchId,
                    new WorkOrderCustomer(customer.firstNames(), customer.paternalSurname(), customer.maternalSurname(), customer.phone()),
                    new ReceivedItem(item.description(), item.plate(), item.brand(), item.model(), item.mileage(), item.serial(), item.condition(), item.accessories()),
                    problem,
                    promisedOn);
        }
    }

    record WorkOrderItemsRequest(@NotEmpty @Size(max = 100) List<@Valid SaleLineRequest> lines) {}

    record WorkOrderDecisionRequest(@NotEmpty @Size(max = 100) List<@NotNull UUID> itemIds, @NotNull ItemDecision decision, @NotNull ApprovalMethod method, @Size(max = 200) String note) {}

    record WorkOrderStatusRequest(@NotNull WorkOrderStatus status, @Size(max = 200) String note) {}

    record WorkOrderChargeRequest(@NotNull @Valid SalePaymentRequest payment) {}

    record WorkOrderSettingsRequest(boolean requireSignature) {}

    @PostMapping("/work-orders")
    @ResponseStatus(HttpStatus.CREATED)
    WorkOrderView receive(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody NewWorkOrderRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "work-orders.receive", request, () -> orders.receive(context, request.toRequest()));
    }

    @GetMapping("/branches/{branchId}/work-orders")
    List<WorkOrderRow> branchOrders(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return orders.branchOrders(access.enter(person, businessId), branchId);
    }

    @GetMapping("/work-orders/{orderId}")
    WorkOrderView detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId) {
        return orders.detail(access.enter(person, businessId), orderId);
    }

    @PostMapping("/work-orders/{orderId}/items")
    @ResponseStatus(HttpStatus.CREATED)
    WorkOrderView quote(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID orderId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody WorkOrderItemsRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "work-orders.quote." + orderId, request,
                () -> orders.quote(context, orderId, request.lines().stream().map(SaleLineRequest::toLine).toList()));
    }

    @PostMapping("/work-orders/{orderId}/approvals")
    @ResponseStatus(HttpStatus.CREATED)
    WorkOrderView decide(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID orderId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody WorkOrderDecisionRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "work-orders.decide." + orderId, request,
                () -> orders.decide(context, orderId, request.itemIds(), request.decision(), request.method(), request.note()));
    }

    @PostMapping("/work-orders/{orderId}/status")
    @ResponseStatus(HttpStatus.CREATED)
    WorkOrderView move(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID orderId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody WorkOrderStatusRequest request) {
        var context = access.enter(person, businessId);
        return once(person, businessId, key, "work-orders.move." + orderId, request, () -> orders.move(context, orderId, request.status(), request.note()));
    }

    @PostMapping("/work-orders/{orderId}/charge")
    @ResponseStatus(HttpStatus.CREATED)
    WorkOrderView charge(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID orderId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody WorkOrderChargeRequest request) {
        var context = access.enter(person, businessId);
        var payment = request.payment();
        return once(person, businessId, key, "work-orders.charge." + orderId, request,
                () -> orders.charge(context, orderId, new SalePayment(payment.method(), payment.tenderedCents(), Boolean.TRUE.equals(payment.walletConfirmed()))));
    }

    @GetMapping("/work-order-settings")
    WorkOrderSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return orders.settings(access.enter(person, businessId));
    }

    @PutMapping("/work-order-settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeSettings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody WorkOrderSettingsRequest request) {
        orders.changeSettings(access.enter(person, businessId), new WorkOrderSettings(request.requireSignature()));
    }

    private WorkOrderView once(AuthenticatedPerson person, UUID businessId, String key, String operation, Object request, Supplier<WorkOrderView> work) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        return idempotency.run(businessId, person.personId(), key, operation, request, WorkOrderView.class, work);
    }
}
