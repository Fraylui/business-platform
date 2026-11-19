package com.businessplatform.sales.application;

import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.SaleCash.LayawayIncome;
import com.businessplatform.cash.SaleCash.LayawayRefund;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.common.PartyFields;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.SaleStock.TakeBack;
import com.businessplatform.sales.application.SaleUseCases.AgreedLine;
import com.businessplatform.sales.application.SaleUseCases.Checkout;
import com.businessplatform.sales.application.port.LayawayStore;
import com.businessplatform.sales.application.port.LayawayStore.Close;
import com.businessplatform.sales.application.port.LayawayStore.HeldLine;
import com.businessplatform.sales.application.port.LayawayStore.Locked;
import com.businessplatform.sales.application.port.LayawayStore.NewLayaway;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.SaleStore.NewLine;
import com.businessplatform.sales.domain.LayawayModels.CancelRequest;
import com.businessplatform.sales.domain.LayawayModels.LayawayPayment;
import com.businessplatform.sales.domain.LayawayModels.LayawayPaymentView;
import com.businessplatform.sales.domain.LayawayModels.LayawayRequest;
import com.businessplatform.sales.domain.LayawayModels.LayawayRow;
import com.businessplatform.sales.domain.LayawayModels.LayawayStatus;
import com.businessplatform.sales.domain.LayawayModels.LayawayView;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Holds goods for a customer who pays in installments. The goods leave the shelf at once so nobody else can buy them;
 * each installment enters the register; once everything is paid the goods are delivered as a sale; if it is cancelled
 * they go back on the shelf and what was paid is given back unless decided otherwise.
 */
@Service
public class LayawayUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final int LONGEST_HOLD_DAYS = 365;

    private final LayawayStore store;
    private final SaleStore sales;
    private final SaleUseCases selling;
    private final SaleStock stock;
    private final SaleCash cash;
    private final Clock clock;

    public LayawayUseCases(LayawayStore store, SaleStore sales, SaleUseCases selling, SaleStock stock, SaleCash cash, Clock clock) {
        this.store = store;
        this.sales = sales;
        this.selling = selling;
        this.stock = stock;
        this.cash = cash;
        this.clock = clock;
    }

    public LayawayView create(AccessContext context, LayawayRequest request) {
        requireSeller(context, request.branchId());
        var customer = request.customer();
        if (customer == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_NAME", "Escribe los nombres del cliente.");
        }
        var firstNames = PartyFields.requiredName(customer.firstNames(), 80, "Escribe los nombres del cliente.");
        var paternal = PartyFields.optionalName(customer.paternalSurname(), 60, "El apellido paterno");
        var maternal = PartyFields.optionalName(customer.maternalSurname(), 60, "El apellido materno");
        var today = today();
        if (request.dueOn() == null || request.dueOn().isBefore(today) || request.dueOn().isAfter(today.plusDays(LONGEST_HOLD_DAYS))) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_DUE_DATE", "La fecha límite debe ser desde hoy y dentro de un año.");
        }
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            if (!sales.branchExists(businessId, request.branchId())) {
                throw DomainException.notFound();
            }
            var layawayId = UUID.randomUUID();
            var lines = selling.prepareLines(
                    new Checkout(businessId, layawayId, request.branchId(), today, false, context, SaleStock.Purpose.LAYAWAY), request.lines());
            var total = lines.stream().mapToLong(NewLine::totalCents).sum();
            if (total <= 0) {
                throw new DomainException(Kind.UNPROCESSABLE, "INVALID_LINE", "Revisa los productos que se separan.");
            }
            requireWithinBalance(request.payment().amountCents(), total);
            var held = new ArrayList<HeldLine>();
            for (var index = 0; index < lines.size(); index++) {
                held.add(new HeldLine(lines.get(index), request.lines().get(index).presentationId()));
            }
            store.insert(businessId, new NewLayaway(
                    layawayId, store.nextNumber(businessId), request.branchId(), firstNames, paternal, maternal, total, request.dueOn(), context.personId()), held);
            receive(context, layawayId, request.branchId(), request.payment());
            return view(businessId, layawayId);
        });
    }

    public LayawayView pay(AccessContext context, UUID layawayId, LayawayPayment payment) {
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var layaway = lockOpen(context, layawayId);
            requireWithinBalance(payment.amountCents(), layaway.totalCents() - layaway.paidCents());
            receive(context, layawayId, layaway.branchId(), payment);
            return view(businessId, layawayId);
        });
    }

    /** Only a fully paid layaway is delivered, and it becomes a sale at the prices agreed. */
    public LayawayView deliver(AccessContext context, UUID layawayId) {
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var layaway = lockOpen(context, layawayId);
            if (layaway.paidCents() < layaway.totalCents()) {
                var missing = layaway.totalCents() - layaway.paidCents();
                throw new DomainException(
                        Kind.CONFLICT, "LAYAWAY_NOT_PAID", "Falta pagar S/ %d.%02d para entregarlo.".formatted(missing / 100, missing % 100));
            }
            var held = store.held(businessId, layawayId);
            putBack(context, layaway, held);
            var sale = selling.recordAgreed(
                    context, layaway.branchId(),
                    held.stream()
                            .map(item -> new AgreedLine(
                                    item.productId(), item.variantId(), item.presentationId(), item.quantity(), item.unitPriceCents(), item.unitPriceCents(),
                                    item.serials(), null))
                            .toList(),
                    null, mainMethod(businessId, layawayId));
            store.insertClose(businessId, new Close(layawayId, LayawayStatus.DELIVERED, sale.id(), null, 0, null, context.personId()));
            return view(businessId, layawayId);
        });
    }

    /** Cancelling needs permission to void, within the role's amount, because money may leave the register. */
    public LayawayView cancel(AccessContext context, UUID layawayId, CancelRequest request) {
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var layaway = store.lock(businessId, layawayId).orElseThrow(DomainException::notFound);
            if (!context.allows(Permission.SALES_VOID, layaway.branchId(), layaway.createdBy())) {
                throw DomainException.forbidden();
            }
            if (layaway.closed()) {
                throw closed();
            }
            var refund = request.refundCents() == null ? layaway.paidCents() : request.refundCents();
            if (refund < 0 || refund > layaway.paidCents()) {
                throw new DomainException(Kind.UNPROCESSABLE, "INVALID_REFUND", "Lo devuelto no puede pasar lo que se pagó.");
            }
            if (!context.withinLimit(LimitKey.VOID_CENTS, refund)) {
                throw new DomainException(Kind.FORBIDDEN, "VOID_LIMIT_EXCEEDED", "Este monto supera lo que tu rol puede devolver.");
            }
            var method = refund == 0 ? null : request.refundMethod() == null ? mainMethod(businessId, layawayId) : request.refundMethod();
            putBack(context, layaway, store.held(businessId, layawayId));
            store.insertClose(businessId, new Close(layawayId, LayawayStatus.CANCELLED, null, request.reason().strip(), refund, method, context.personId()));
            if (refund > 0) {
                cash.recordLayawayRefund(businessId, new LayawayRefund(layawayId, layaway.branchId(), context.personId(), SaleCash.Method.valueOf(method.name()), refund));
            }
            return view(businessId, layawayId);
        });
    }

    public LayawayView detail(AccessContext context, UUID layawayId) {
        var layaway = store.find(context.businessId(), layawayId, today()).orElseThrow(DomainException::notFound);
        if (!context.allows(Permission.SALES_SELL, layaway.branchId(), context.personId())) {
            throw DomainException.notFound();
        }
        return layaway;
    }

    public List<LayawayRow> branchLayaways(AccessContext context, UUID branchId) {
        requireSeller(context, branchId);
        return store.branchLayaways(context.businessId(), branchId, today());
    }

    /** Whoever sells at the branch may hold goods and take installments there. */
    private static void requireSeller(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
    }

    private Locked lockOpen(AccessContext context, UUID layawayId) {
        var layaway = store.lock(context.businessId(), layawayId).orElseThrow(DomainException::notFound);
        requireSeller(context, layaway.branchId());
        if (layaway.closed()) {
            throw closed();
        }
        return layaway;
    }

    private static DomainException closed() {
        return new DomainException(Kind.CONFLICT, "LAYAWAY_CLOSED", "Este separado ya se entregó o se canceló.");
    }

    private static void requireWithinBalance(long amount, long balance) {
        if (amount <= 0 || amount > balance) {
            throw new DomainException(Kind.UNPROCESSABLE, "PAYMENT_EXCEEDS_BALANCE", "El abono no puede pasar lo que falta pagar.");
        }
    }

    private void receive(AccessContext context, UUID layawayId, UUID branchId, LayawayPayment payment) {
        var paymentId = UUID.randomUUID();
        store.insertPayment(context.businessId(), paymentId, layawayId, payment.method(), payment.amountCents(), context.personId());
        cash.recordLayawayPayment(context.businessId(), new LayawayIncome(
                paymentId, branchId, context.personId(), SaleCash.Method.valueOf(payment.method().name()), payment.amountCents()));
    }

    /** The goods held go back on the shelf, to the same lots and serials, with the cost they carried. */
    private void putBack(AccessContext context, Locked layaway, List<LayawayStore.Held> held) {
        var releaseId = UUID.randomUUID();
        for (var item : held) {
            stock.takeBack(context.businessId(), new TakeBack(
                    releaseId, layaway.id(), item.productId(), item.variantId(), layaway.branchId(), item.baseQuantity(), item.costCents(), item.serials(),
                    context.personId(), SaleStock.Purpose.LAYAWAY));
        }
    }

    /** The method most of the money came in by; on a tie, the one used first. */
    private PaymentMethod mainMethod(UUID businessId, UUID layawayId) {
        var payments = view(businessId, layawayId).payments();
        var totals = payments.stream().collect(Collectors.groupingBy(LayawayPaymentView::method, Collectors.summingLong(LayawayPaymentView::amountCents)));
        return payments.stream()
                .map(LayawayPaymentView::method)
                .distinct()
                .max(Comparator.comparingLong(totals::get))
                .orElse(PaymentMethod.CASH);
    }

    private LayawayView view(UUID businessId, UUID layawayId) {
        return store.find(businessId, layawayId, today()).orElseThrow(DomainException::notFound);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }
}
