package com.businessplatform.sales.adapter.in;

import com.businessplatform.einvoice.ElectronicReceipts;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.adapter.in.SalesController.ReceiptRequest;
import com.businessplatform.sales.adapter.in.SalesController.SalePaymentRequest;
import com.businessplatform.sales.application.TableOrderUseCases;
import com.businessplatform.sales.domain.SaleModels.ReceiptChoice;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.sales.domain.TableOrderModels.Bill;
import com.businessplatform.sales.domain.TableOrderModels.KitchenRound;
import com.businessplatform.sales.domain.TableOrderModels.MoveRequest;
import com.businessplatform.sales.domain.TableOrderModels.OpenOrderRequest;
import com.businessplatform.sales.domain.TableOrderModels.OrderCharge;
import com.businessplatform.sales.domain.TableOrderModels.OrderChargeRequest;
import com.businessplatform.sales.domain.TableOrderModels.OrderView;
import com.businessplatform.sales.domain.TableOrderModels.RoundLineRequest;
import com.businessplatform.sales.domain.TableOrderModels.RoundRequest;
import com.businessplatform.sales.domain.TableOrderModels.VoidLineRequest;
import com.businessplatform.team.BusinessAccess;
import java.util.List;
import java.util.UUID;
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

/**
 * Orders at a table or to take away, and the kitchen. Opening an order and sending a round may carry an
 * Idempotency-Key, so a repeated tap does not open two orders or send a round twice.
 */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class TableOrderController {

    private final BusinessAccess access;
    private final TableOrderUseCases orders;
    private final IdempotencyGuard idempotency;

    TableOrderController(BusinessAccess access, TableOrderUseCases orders, IdempotencyGuard idempotency) {
        this.access = access;
        this.orders = orders;
        this.idempotency = idempotency;
    }

    /** Without {@code takeaway}, the order is for the table given. */
    record OpenOrderBody(UUID branchId, UUID tableId, Boolean takeaway, String customerName) {

        OpenOrderRequest toRequest() {
            return new OpenOrderRequest(branchId, tableId, Boolean.TRUE.equals(takeaway), customerName);
        }
    }

    record RoundLineBody(UUID productId, UUID variantId, UUID presentationId, Long quantity, String note, List<UUID> choices) {}

    record RoundBody(List<RoundLineBody> lines) {

        RoundRequest toRequest() {
            return new RoundRequest(lines == null ? null : lines.stream()
                    .map(line -> line == null ? null : new RoundLineRequest(line.productId(), line.variantId(), line.presentationId(),
                            line.quantity() == null ? 0 : line.quantity(), line.note(), line.choices() == null ? List.of() : line.choices()))
                    .toList());
        }
    }

    record VoidLineBody(String reason, Boolean cooked) {}

    record OrderChargeBody(List<UUID> lineIds, SalePaymentRequest payment, ReceiptRequest receipt) {

        OrderChargeRequest toRequest() {
            var paid = payment == null ? null
                    : new SalePayment(payment.method(), payment.tenderedCents(), Boolean.TRUE.equals(payment.walletConfirmed()));
            var choice = receipt == null ? null : new ReceiptChoice(receipt.kind(), receipt.buyer() == null ? null
                    : new ElectronicReceipts.Buyer(receipt.buyer().documentType(), receipt.buyer().documentNumber(), receipt.buyer().name()),
                    receipt.customerId());
            return new OrderChargeRequest(lineIds, paid, choice);
        }
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderView open(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId,
                   @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody OpenOrderBody body) {
        var context = access.enter(person, businessId);
        var request = body.toRequest();
        return idempotency.run(businessId, person.personId(), key, "order.open", request, OrderView.class, () -> orders.open(context, request));
    }

    @PostMapping("/orders/{orderId}/rounds")
    OrderView round(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId,
                    @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody RoundBody body) {
        var context = access.enter(person, businessId);
        var request = body.toRequest();
        return idempotency.run(businessId, person.personId(), key, "order.round." + orderId, request, OrderView.class,
                () -> orders.addRound(context, orderId, request));
    }

    @PostMapping("/orders/{orderId}/charge")
    @ResponseStatus(HttpStatus.CREATED)
    OrderCharge charge(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId,
                       @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody OrderChargeBody body) {
        var context = access.enter(person, businessId);
        var request = body.toRequest();
        return idempotency.run(businessId, person.personId(), key, "order.charge." + orderId, request, OrderCharge.class,
                () -> orders.charge(context, orderId, request));
    }

    @GetMapping("/orders/{orderId}/bill")
    Bill bill(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId) {
        return orders.bill(access.enter(person, businessId), orderId);
    }

    @PostMapping("/orders/{orderId}/lines/{lineId}/void")
    OrderView voidLine(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId,
                       @PathVariable UUID lineId, @RequestBody VoidLineBody body) {
        return orders.voidLine(access.enter(person, businessId), orderId, lineId, new VoidLineRequest(body.reason(), Boolean.TRUE.equals(body.cooked())));
    }

    @PostMapping("/orders/{orderId}/move")
    OrderView move(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId,
                   @RequestBody MoveRequest request) {
        return orders.move(access.enter(person, businessId), orderId, request);
    }

    @PostMapping("/orders/{orderId}/cancel")
    OrderView cancel(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId) {
        return orders.cancel(access.enter(person, businessId), orderId);
    }

    @GetMapping("/orders/{orderId}")
    OrderView detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId) {
        return orders.detail(access.enter(person, businessId), orderId);
    }

    @GetMapping("/branches/{branchId}/orders")
    List<OrderView> open(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return orders.openOrders(access.enter(person, businessId), branchId);
    }

    @GetMapping("/branches/{branchId}/kitchen")
    List<KitchenRound> kitchen(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return orders.kitchen(access.enter(person, businessId), branchId);
    }

    @PostMapping("/orders/{orderId}/rounds/{round}/ready")
    OrderView ready(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID orderId,
                    @PathVariable int round) {
        return orders.ready(access.enter(person, businessId), orderId, round);
    }
}
