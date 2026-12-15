package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.SaleStock.TakeBack;
import com.businessplatform.inventory.SaleStock.Withdrawal;
import com.businessplatform.sales.application.SaleUseCases.AgreedLine;
import com.businessplatform.sales.application.SaleUseCases.AgreedPart;
import com.businessplatform.sales.application.port.FoodStore;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.TableOrderStore;
import com.businessplatform.sales.application.port.TableOrderStore.LockedOrder;
import com.businessplatform.sales.application.port.TableOrderStore.NewLine;
import com.businessplatform.sales.application.port.TableOrderStore.NewOrder;
import com.businessplatform.sales.domain.ComboModels.ComboGroup;
import com.businessplatform.sales.domain.ComboRules;
import com.businessplatform.sales.domain.FoodModels.StockMoment;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.sales.domain.TableOrderModels.Bill;
import com.businessplatform.sales.domain.TableOrderModels.BillLine;
import com.businessplatform.sales.domain.TableOrderModels.KitchenRound;
import com.businessplatform.sales.domain.TableOrderModels.KitchenStatus;
import com.businessplatform.sales.domain.TableOrderModels.LineStatus;
import com.businessplatform.sales.domain.TableOrderModels.MoveRequest;
import com.businessplatform.sales.domain.TableOrderModels.OpenOrderRequest;
import com.businessplatform.sales.domain.TableOrderModels.OrderCharge;
import com.businessplatform.sales.domain.TableOrderModels.OrderChargeRequest;
import com.businessplatform.sales.domain.TableOrderModels.OrderStatus;
import com.businessplatform.sales.domain.TableOrderModels.OrderView;
import com.businessplatform.sales.domain.TableOrderModels.RoundLineRequest;
import com.businessplatform.sales.domain.TableOrderModels.RoundRequest;
import com.businessplatform.sales.domain.TableOrderModels.VoidLineRequest;
import com.businessplatform.sales.domain.TableOrderRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Orders kept open while the customer eats. Waiters open them at a table or to take away and send rounds to the
 * kitchen; the kitchen marks each round ready. Charging turns the lines into ordinary sales.
 */
@Service
public class TableOrderUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private final TableOrderStore store;
    private final FoodStore food;
    private final SaleStore sales;
    private final SaleStock stock;
    private final BusinessEvents events;
    private final SaleUseCases selling;
    private final ComboUseCases combos;
    private final Clock clock;

    public TableOrderUseCases(
            TableOrderStore store, FoodStore food, SaleStore sales, SaleStock stock, BusinessEvents events, SaleUseCases selling, ComboUseCases combos,
            Clock clock) {
        this.store = store;
        this.food = food;
        this.sales = sales;
        this.stock = stock;
        this.events = events;
        this.selling = selling;
        this.combos = combos;
        this.clock = clock;
    }

    /**
     * Charges the order, whole or by dish. Each part is an ordinary sale at the prices the order took, with its receipt,
     * its cash and the waiter's commission. A dish whose stock left at the kitchen is not taken again.
     */
    public OrderCharge charge(AccessContext context, UUID orderId, OrderChargeRequest request) {
        if (request == null || request.payment() == null) {
            throw new DomainException(Kind.INVALID, "PAYMENT_REQUIRED", "Indica cómo paga el cliente.");
        }
        var businessId = context.businessId();
        var sale = store.inTransaction(businessId, () -> {
            var order = openOrderFor(context, orderId);
            if (!context.allows(Permission.SALES_SELL, order.branchId(), context.personId())) {
                throw DomainException.forbidden();
            }
            var all = store.lines(businessId, orderId);
            var open = all.stream().filter(line -> line.status() == LineStatus.OPEN && line.parentLineId() == null).toList();
            var wanted = request.lineIds() == null
                    ? open.stream().map(TableOrderStore.StoredLine::id).toList()
                    : List.copyOf(new HashSet<>(request.lineIds()));
            if (wanted.isEmpty()) {
                throw new DomainException(Kind.UNPROCESSABLE, "NOTHING_TO_CHARGE", "Esta cuenta no tiene platos por cobrar.");
            }
            var chosen = open.stream().filter(line -> wanted.contains(line.id())).toList();
            if (chosen.size() != wanted.size()) {
                throw new DomainException(Kind.CONFLICT, "LINE_NOT_OPEN", "Uno de los platos ya se cobró, se anuló o es parte de un menú.");
            }
            if (chosen.size() < open.size() && !food.settings(businessId).splitBill()) {
                throw new DomainException(Kind.UNPROCESSABLE, "SPLIT_NOT_ALLOWED", "Este negocio cobra la cuenta completa.");
            }
            // The options of a menu are charged with it: they are not lines of the sale, so the receipt shows the menu at its price.
            var options = all.stream()
                    .filter(line -> line.status() == LineStatus.OPEN && line.parentLineId() != null && wanted.contains(line.parentLineId()))
                    .toList();
            var agreed = chosen.stream()
                    .map(line -> new AgreedLine(line.productId(), line.variantId(), line.presentationId(), line.quantity(), line.unitPriceCents(),
                            line.unitPriceCents(), List.of(), order.waiterId(), line.stockTaken() ? line.id() : null, line.stockCostCents(),
                            options.stream()
                                    .filter(option -> line.id().equals(option.parentLineId()) && option.takesStock())
                                    .map(option -> new AgreedPart(option.productId(), option.variantId(), option.baseQuantity(), option.stockTaken(),
                                            option.stockCostCents()))
                                    .toList()))
                    .toList();
            // Each menu's options leave the stock with the sale and add their cost to the menu's line, so Margins shows what it cost.
            var detail = selling.recordAgreed(context, order.branchId(), agreed, request.payment(), null, request.receipt());
            var optionIds = options.stream().map(TableOrderStore.StoredLine::id).toList();
            if (!optionIds.isEmpty() && store.charge(businessId, optionIds, detail.id()) != optionIds.size()) {
                throw new DomainException(Kind.CONFLICT, "LINE_NOT_OPEN", "Uno de los platos ya se cobró o se anuló.");
            }
            if (store.charge(businessId, wanted, detail.id()) != wanted.size()) {
                throw new DomainException(Kind.CONFLICT, "LINE_NOT_OPEN", "Uno de los platos ya se cobró o se anuló.");
            }
            store.closeIfDone(businessId, orderId);
            events.publish(businessId, new NewEvent("order.charged", "table_order", orderId, context.personId(), order.branchId(),
                    Map.of("lines", wanted.size(), "totalCents", detail.totalCents())));
            return detail;
        });
        return new OrderCharge(store.order(businessId, orderId).orElseThrow(), sale);
    }

    /** The pre-bill: what is still open, for the customer to check before paying. */
    public Bill bill(AccessContext context, UUID orderId) {
        var order = detail(context, orderId);
        var lines = order.lines().stream()
                .filter(line -> line.status() == LineStatus.OPEN)
                .map(line -> new BillLine(line.name(), line.quantity(), line.unitPriceCents(), line.totalCents()))
                .toList();
        return new Bill(order.code(), order.tableName(), order.takeawayNumber(), order.waiterName(), clock.instant(), lines, order.openTotalCents(),
                "Precuenta. No es comprobante de pago.");
    }


    public OrderView open(AccessContext context, OpenOrderRequest request) {
        if (request == null || request.branchId() == null) {
            throw new DomainException(Kind.INVALID, "BRANCH_REQUIRED", "Indica la sucursal.");
        }
        var branchId = request.branchId();
        requireServer(context, branchId);
        var businessId = context.businessId();
        var abilities = store.foodAbilities(businessId);
        var takeaway = request.tableId() == null;
        if (takeaway && !request.takeaway()) {
            throw new DomainException(Kind.INVALID, "TABLE_REQUIRED", "Elige una mesa o marca que es para llevar.");
        }
        if (!takeaway && request.takeaway()) {
            throw new DomainException(Kind.INVALID, "TABLE_OR_TAKEAWAY", "Una cuenta es de una mesa o para llevar, no las dos.");
        }
        if (takeaway ? !abilities.contains("TAKEAWAY_ORDERS") : !abilities.contains("TABLE_SERVICE")) {
            throw new DomainException(Kind.FORBIDDEN, takeaway ? "TAKEAWAY_NOT_ENABLED" : "TABLES_NOT_ENABLED",
                    takeaway ? "Este negocio no tiene activados los pedidos para llevar." : "Este negocio no tiene activadas las mesas.");
        }
        var customerName = takeaway ? TableOrderRules.customerName(request.customerName(), food.settings(businessId).takeawayName()) : null;
        var id = store.inTransaction(businessId, () -> {
            if (!store.branchExists(businessId, branchId)) {
                throw DomainException.notFound();
            }
            if (!takeaway && !store.activeTableOf(businessId, branchId, request.tableId())) {
                throw DomainException.notFound();
            }
            var number = store.nextNumber(businessId);
            var takeawayNumber = takeaway ? store.nextTakeawayNumber(businessId, branchId, today()) : null;
            var orderId = store.insertOrder(businessId, new NewOrder(number, branchId, request.tableId(), takeawayNumber, customerName, context.personId()));
            events.publish(businessId, new NewEvent("order.opened", "table_order", orderId, context.personId(), branchId, Map.of()));
            return orderId;
        });
        return store.order(businessId, id).orElseThrow();
    }

    /** A new round: its dishes go to the kitchen together, and with that setting their stock leaves now. */
    public OrderView addRound(AccessContext context, UUID orderId, RoundRequest request) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var order = openOrderFor(context, orderId);
            var lines = TableOrderRules.checkRound(request == null ? null : request.lines(), order.lines());
            var round = order.rounds() + 1;
            var atKitchen = food.settings(businessId).stockMoment() == StockMoment.ON_KITCHEN;
            var allowShortage = sales.settings(businessId).allowSaleWithoutStock();
            for (var line : lines) {
                addLine(context, order, round, line, atKitchen, allowShortage, null);
            }
            store.setRounds(businessId, orderId, round);
            events.publish(businessId, new NewEvent("order.round", "table_order", orderId, context.personId(), order.branchId(),
                    Map.of("round", round, "lines", lines.size())));
            return null;
        });
        return store.order(businessId, orderId).orElseThrow();
    }

    /** A menu's options go in as lines of their own under it, at no price: the kitchen sees them, the menu's price pays for them. */
    private void addLine(AccessContext context, LockedOrder order, int round, RoundLineRequest request, boolean atKitchen, boolean allowShortage,
                         UUID parentLineId) {
        var businessId = context.businessId();
        var product = stock.lockForSale(businessId, request.productId())
                .filter(SaleStock.Sellable::active)
                .orElseThrow(() -> new DomainException(Kind.UNPROCESSABLE, "PRODUCT_NOT_FOR_SALE", "Ese plato ya no está a la venta."));
        if (food.isSoldOut(businessId, order.branchId(), product.id(), today())) {
            throw new DomainException(Kind.CONFLICT, "SOLD_OUT_TODAY", "%s se acabó por hoy.".formatted(product.name()));
        }
        if (product.controlled()) {
            throw new DomainException(Kind.UNPROCESSABLE, "CONTROLLED_PRODUCT", "%s no se vende desde las mesas.".formatted(product.name()));
        }
        var variant = request.variantId() == null
                ? (product.variants().size() == 1 ? product.variants().getFirst() : null)
                : product.variants().stream().filter(item -> item.id().equals(request.variantId())).findFirst().orElse(null);
        if (variant == null) {
            throw new DomainException(Kind.INVALID, "VARIANT_REQUIRED", "Elige la variante de %s.".formatted(product.name()));
        }
        var presentation = request.presentationId() == null
                ? product.presentations().stream().findFirst().orElse(null)
                : product.presentations().stream().filter(item -> item.id().equals(request.presentationId())).findFirst().orElse(null);
        if (presentation == null) {
            throw DomainException.notFound();
        }
        var baseQuantity = SaleRules.baseQuantity(request.quantity(), presentation.factor(), product.wholeUnitsOnly());
        var name = new StringBuilder(product.name());
        if (product.variants().size() > 1) {
            name.append(' ').append(variant.name());
        }
        if (product.presentations().size() > 1) {
            name.append(" (").append(presentation.name()).append(')');
        }
        var groups = parentLineId == null ? combos.groupsOf(businessId, product.id()) : List.<ComboGroup>of();
        var choices = ComboRules.choices(product.name(), groups, request.choices());
        var lineId = store.insertLine(businessId, new NewLine(
                order.id(), round, product.id(), variant.id(), presentation.id(), name.toString(), presentation.factor(), request.quantity(), baseQuantity,
                parentLineId == null ? presentation.priceCents() : 0, TableOrderRules.note(request.note()), context.personId(), parentLineId,
                !product.service()));
        for (var choice : choices) {
            addLine(context, order, round, new RoundLineRequest(choice, null, null, request.quantity(), null, List.of()), atKitchen, allowShortage, lineId);
        }
        if (atKitchen && !product.service()) {
            var taken = stock.withdraw(businessId, new Withdrawal(
                    lineId, product.id(), variant.id(), order.branchId(), baseQuantity, List.of(), allowShortage, today(), context.personId(),
                    SaleStock.Purpose.SALE));
            store.markStockTaken(businessId, lineId, taken.costCents());
        }
    }

    /**
     * Voids a dish still to be charged. Before the kitchen finished it, the waiter may; once it is ready, only who can
     * void sales. Stock already taken goes back unless it was cooked: what was cooked stays out.
     */
    public OrderView voidLine(AccessContext context, UUID orderId, UUID lineId, VoidLineRequest request) {
        var reason = TableOrderRules.reason(request == null ? null : request.reason());
        var cooked = request != null && request.cooked();
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var order = openOrderFor(context, orderId);
            var line = store.line(businessId, orderId, lineId).orElseThrow(DomainException::notFound);
            if (line.status() != LineStatus.OPEN) {
                throw new DomainException(Kind.CONFLICT, "LINE_NOT_OPEN", "Ese plato ya se cobró o se anuló.");
            }
            if (line.parentLineId() != null) {
                throw new DomainException(Kind.UNPROCESSABLE, "CHOICE_PART_OF_MENU", "Esa opción es parte de un menú: anula el menú.");
            }
            if (line.kitchenStatus() == KitchenStatus.READY && !context.allows(Permission.SALES_VOID, order.branchId(), context.personId())) {
                throw DomainException.forbidden();
            }
            var options = store.lines(businessId, orderId).stream()
                    .filter(item -> lineId.equals(item.parentLineId()) && item.status() == LineStatus.OPEN)
                    .toList();
            store.voidLine(businessId, lineId, reason, cooked, context.personId());
            store.voidChildren(businessId, lineId, reason, cooked, context.personId());
            for (var voided : Stream.concat(Stream.of(line), options.stream()).toList()) {
                if (!voided.takesStock()) {
                    continue;
                }
                if (voided.stockTaken()) {
                    stock.takeBack(businessId, new TakeBack(
                            UUID.randomUUID(), voided.id(), voided.productId(), voided.variantId(), order.branchId(), voided.baseQuantity(),
                            voided.stockCostCents(), List.of(), context.personId(), SaleStock.Purpose.SALE));
                }
                if (cooked) {
                    // The food is gone even though nobody paid for it: it leaves the stock as a loss, so Reports shows it.
                    stock.withdraw(businessId, new Withdrawal(UUID.randomUUID(), voided.productId(), voided.variantId(), order.branchId(),
                            voided.baseQuantity(), List.of(), true, today(), context.personId(), SaleStock.Purpose.WASTE));
                }
            }
            store.closeIfDone(businessId, orderId);
            events.publish(businessId, new NewEvent("order.line-voided", "table_order", orderId, context.personId(), order.branchId(),
                    Map.of("cooked", cooked)));
            return null;
        });
        return store.order(businessId, orderId).orElseThrow();
    }

    public OrderView move(AccessContext context, UUID orderId, MoveRequest request) {
        if (request == null || request.tableId() == null) {
            throw new DomainException(Kind.INVALID, "TABLE_REQUIRED", "Elige la mesa nueva.");
        }
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var order = openOrderFor(context, orderId);
            if (order.tableId() == null) {
                throw new DomainException(Kind.UNPROCESSABLE, "TAKEAWAY_HAS_NO_TABLE", "Un pedido para llevar no tiene mesa.");
            }
            if (!store.activeTableOf(businessId, order.branchId(), request.tableId())) {
                throw DomainException.notFound();
            }
            store.moveTo(businessId, orderId, request.tableId());
            events.publish(businessId, new NewEvent("order.moved", "table_order", orderId, context.personId(), order.branchId(), Map.of()));
            return null;
        });
        return store.order(businessId, orderId).orElseThrow();
    }

    /** Cancels an order opened by mistake, so its table is free again. Only an order without dishes can go. */
    public OrderView cancel(AccessContext context, UUID orderId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var order = openOrderFor(context, orderId);
            if (!store.cancelEmpty(businessId, orderId)) {
                throw new DomainException(Kind.CONFLICT, "ORDER_NOT_EMPTY", "La cuenta tiene platos. Anúlalos o cóbralos antes de cancelarla.");
            }
            events.publish(businessId, new NewEvent("order.cancelled", "table_order", orderId, context.personId(), order.branchId(), Map.of()));
            return null;
        });
        return store.order(businessId, orderId).orElseThrow();
    }

    public OrderView detail(AccessContext context, UUID orderId) {
        var order = store.order(context.businessId(), orderId).orElseThrow(DomainException::notFound);
        if (!canServe(context, order.branchId()) && !context.allows(Permission.KITCHEN_VIEW, order.branchId(), context.personId())) {
            throw DomainException.notFound();
        }
        return order;
    }

    public List<OrderView> openOrders(AccessContext context, UUID branchId) {
        requireServer(context, branchId);
        return store.openOrders(context.businessId(), branchId);
    }

    public List<KitchenRound> kitchen(AccessContext context, UUID branchId) {
        requireKitchen(context, branchId);
        return store.kitchen(context.businessId(), branchId);
    }

    /** The kitchen finished a round: the waiter sees it on the table. */
    public OrderView ready(AccessContext context, UUID orderId, int round) {
        var businessId = context.businessId();
        var order = store.order(businessId, orderId).orElseThrow(DomainException::notFound);
        requireKitchen(context, order.branchId());
        store.inTransaction(businessId, () -> {
            if (store.markRoundReady(businessId, orderId, round) > 0) {
                events.publish(businessId, new NewEvent("order.ready", "table_order", orderId, context.personId(), order.branchId(), Map.of("round", round)));
            }
            return null;
        });
        return store.order(businessId, orderId).orElseThrow();
    }

    /** Locks the order and checks it is open and that the person serves in its branch. */
    LockedOrder openOrderFor(AccessContext context, UUID orderId) {
        var order = store.lockOrder(context.businessId(), orderId).orElseThrow(DomainException::notFound);
        if (!canServe(context, order.branchId())) {
            throw DomainException.notFound();
        }
        if (order.status() != OrderStatus.OPEN) {
            throw new DomainException(Kind.CONFLICT, "ORDER_CLOSED", "Esa cuenta ya está cerrada.");
        }
        return order;
    }

    private static boolean canServe(AccessContext context, UUID branchId) {
        return context.allows(Permission.TABLES_SERVE, branchId, context.personId()) || context.allows(Permission.SALES_SELL, branchId, context.personId());
    }

    private static void requireServer(AccessContext context, UUID branchId) {
        if (!canServe(context, branchId)) {
            throw DomainException.notFound();
        }
    }

    private void requireKitchen(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.KITCHEN_VIEW, branchId, context.personId())) {
            throw DomainException.notFound();
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }
}
