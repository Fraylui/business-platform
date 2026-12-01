package com.businessplatform.sales.application;

import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.SaleCash.Refund;
import com.businessplatform.commission.SaleCommissions;
import com.businessplatform.commission.SaleCommissions.ReturnedLine;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.customer.CustomerCredit;
import com.businessplatform.customer.CustomerCredit.CreditBack;
import com.businessplatform.einvoice.ElectronicReceipts;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.SaleStock.TakeBack;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.SaleStore.NewReturn;
import com.businessplatform.sales.application.port.SaleStore.Returnable;
import com.businessplatform.sales.application.port.SaleStore.ReturnableLine;
import com.businessplatform.sales.application.port.SaleStore.WalletState;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.ReturnDestination;
import com.businessplatform.sales.domain.SaleModels.ReturnKind;
import com.businessplatform.sales.domain.SaleModels.ReturnLineRequest;
import com.businessplatform.sales.domain.SaleModels.ReturnRequest;
import com.businessplatform.sales.domain.SaleModels.ReturnView;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Corrects a sale without ever editing it. A void undoes everything the same day; a return takes back lines later. What
 * was lent comes off the customer's debt first, and only the rest is given back as money.
 */
@Service
public class SaleReturnUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final long ONE = 1_000;

    private final SaleStore store;
    private final SaleStock stock;
    private final SaleCash cash;
    private final CustomerCredit credit;
    private final SaleCommissions commissions;
    private final Clock clock;
    private final BusinessEvents events;
    private final ElectronicReceipts receipts;

    public SaleReturnUseCases(
            SaleStore store, SaleStock stock, SaleCash cash, CustomerCredit credit, SaleCommissions commissions, Clock clock, BusinessEvents events,
            ElectronicReceipts receipts) {
        this.events = events;
        this.receipts = receipts;
        this.store = store;
        this.stock = stock;
        this.cash = cash;
        this.credit = credit;
        this.commissions = commissions;
        this.clock = clock;
    }

    /** One line being returned, with the money and cost it carries. */
    private record Taking(ReturnableLine line, long quantity, long baseQuantity, long amountCents, long costCents, ReturnDestination destination, List<String> serials) {}

    public ReturnView voidSale(AccessContext context, UUID saleId, String reason) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var sale = lockAllowed(context, saleId);
            if (!LocalDate.ofInstant(sale.soldAt(), BUSINESS_ZONE).equals(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
                throw new DomainException(Kind.CONFLICT, "VOID_ONLY_SAME_DAY", "Solo se anula el mismo día. Usa una devolución.");
            }
            if (store.returnedSoFar(businessId, saleId).any()) {
                throw new DomainException(Kind.CONFLICT, "SALE_ALREADY_RETURNED", "Esta venta ya tiene una anulación o una devolución.");
            }
            var takings = store.returnableLines(businessId, saleId).stream()
                    .map(line -> taking(line, line.quantity(), ReturnDestination.SHELF, line.serials()))
                    .toList();
            return apply(context, sale, ReturnKind.VOID, reason, takings, sale.method());
        });
    }

    public ReturnView returnLines(AccessContext context, UUID saleId, ReturnRequest request) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var sale = lockAllowed(context, saleId);
            var lines = store.returnableLines(businessId, saleId);
            var takings = new ArrayList<Taking>();
            for (var asked : request.lines()) {
                var line = lines.stream().filter(item -> item.id().equals(asked.saleLineId())).findFirst().orElseThrow(DomainException::notFound);
                if (takings.stream().anyMatch(taking -> taking.line().id().equals(line.id()))) {
                    throw new DomainException(Kind.UNPROCESSABLE, "INVALID_RETURN", "Cada producto se indica una sola vez.");
                }
                takings.add(checked(line, asked));
            }
            var method = request.refundMethod() == null ? sale.method() : request.refundMethod();
            return apply(context, sale, ReturnKind.RETURN, request.reason(), takings, method);
        });
    }

    private Returnable lockAllowed(AccessContext context, UUID saleId) {
        var sale = store.lockForReturn(context.businessId(), saleId).orElseThrow(DomainException::notFound);
        if (!context.allows(Permission.SALES_VOID, sale.branchId(), sale.soldBy())) {
            throw DomainException.forbidden();
        }
        return sale;
    }

    private static Taking checked(ReturnableLine line, ReturnLineRequest asked) {
        if (asked.quantity() <= 0 || asked.destination() == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_RETURN", "Revisa la cantidad y el destino de %s.".formatted(line.productName()));
        }
        if (asked.quantity() > line.quantity() - line.returnedQuantity()) {
            throw new DomainException(Kind.UNPROCESSABLE, "RETURN_EXCEEDS_SALE", "No se puede devolver más de lo que se vendió de %s.".formatted(line.productName()));
        }
        var serials = asked.serials() == null ? List.<String>of() : asked.serials().stream().map(String::strip).filter(serial -> !serial.isEmpty()).distinct().toList();
        if (!serials.isEmpty() && !line.serials().containsAll(serials)) {
            throw new DomainException(Kind.UNPROCESSABLE, "SERIAL_NOT_SOLD", "Ese número de serie no salió en esta venta.");
        }
        return taking(line, asked.quantity(), asked.destination(), serials);
    }

    /** Money and cost are the same share of the line as the quantity returned. */
    private static Taking taking(ReturnableLine line, long quantity, ReturnDestination destination, List<String> serials) {
        var baseQuantity = Math.multiplyExact(quantity, line.factor()) / ONE;
        return new Taking(
                line, quantity, baseQuantity, share(line.totalCents(), quantity, line.quantity()), share(line.costCents(), quantity, line.quantity()), destination,
                serials);
    }

    private ReturnView apply(AccessContext context, Returnable sale, ReturnKind kind, String reason, List<Taking> takings, PaymentMethod method) {
        var businessId = context.businessId();
        var total = takings.stream().mapToLong(Taking::amountCents).sum();
        if (!context.withinLimit(LimitKey.VOID_CENTS, total)) {
            throw new DomainException(Kind.FORBIDDEN, "VOID_LIMIT_EXCEEDED", "Este monto supera lo que tu rol puede anular o devolver.");
        }
        var before = store.returnedSoFar(businessId, sale.id());
        var creditBack = Math.min(total, Math.max(0, sale.creditCents() - before.creditCents()));
        var refund = total - creditBack;
        if (refund > 0 && sale.wallet() == WalletState.PENDING) {
            throw new DomainException(Kind.CONFLICT, "WALLET_PENDING", "Primero confirma en Caja si llegó el pago por %s.".formatted(sale.method() == PaymentMethod.YAPE ? "Yape" : "Plin"));
        }
        if (refund > 0 && sale.wallet() == WalletState.MISSING) {
            throw new DomainException(Kind.CONFLICT, "WALLET_NOT_RECEIVED", "El pago de esta venta no llegó, así que no hay dinero que devolver.");
        }
        if (refund > sale.paidCents() - before.refundCents()) {
            throw new DomainException(Kind.UNPROCESSABLE, "RETURN_EXCEEDS_SALE", "No se puede devolver más de lo que se pagó.");
        }
        var returnId = UUID.randomUUID();
        store.insertReturn(businessId, new NewReturn(
                returnId, store.nextReturnNumber(businessId), sale.id(), sale.branchId(), kind, reason.strip(), total, creditBack, refund,
                refund > 0 ? method : null, context.personId()));
        for (var taking : takings) {
            var line = taking.line();
            store.insertReturnLine(businessId, returnId, line.id(), taking.quantity(), taking.baseQuantity(), taking.amountCents(), taking.destination(), taking.serials());
            if (taking.destination() == ReturnDestination.SHELF && line.productId() != null) {
                stock.takeBack(businessId, new TakeBack(
                        returnId, line.stockOperationId() != null ? line.stockOperationId() : sale.id(), line.productId(), line.variantId(), sale.branchId(),
                        taking.baseQuantity(), taking.costCents(), taking.serials(),
                        context.personId(), SaleStock.Purpose.SALE));
            }
        }
        commissions.recordReturn(businessId, returnId, takings.stream()
                .map(taking -> new ReturnedLine(taking.line().id(), taking.quantity(), taking.line().quantity()))
                .toList());
        if (creditBack > 0) {
            credit.creditBack(businessId, new CreditBack(returnId, sale.customerId(), sale.branchId(), creditBack, context.personId()));
        }
        if (refund > 0) {
            cash.recordRefund(businessId, new Refund(returnId, sale.branchId(), context.personId(), SaleCash.Method.valueOf(method.name()), refund));
        }
        correctReceipt(context, sale, kind, reason, takings, returnId, total, before.any());
        events.publish(businessId, new NewEvent(
                kind == ReturnKind.VOID ? "sale.voided" : "return.recorded", "sale", sale.id(), context.personId(), sale.branchId(),
                Map.of("returnId", returnId.toString(), "totalCents", total, "refundCents", refund, "creditBackCents", creditBack, "lines", takings.size())));
        return store.find(businessId, sale.id()).orElseThrow(DomainException::notFound).returns().stream()
                .filter(item -> item.id().equals(returnId))
                .findFirst()
                .orElseThrow(DomainException::notFound);
    }

    /**
     * A sale that gave a receipt or an invoice is corrected with a credit note, in the same transaction as the return.
     * A business that turned invoicing off, or whose setup is broken, still takes the goods back: the note is then
     * left for the owner, who sees the sale without it.
     */
    private void correctReceipt(AccessContext context, Returnable sale, ReturnKind kind, String reason, List<Taking> takings, UUID returnId,
                                long total, boolean returnedBefore) {
        var businessId = context.businessId();
        var original = receipts.forSource(businessId, sale.id()).filter(receipt -> !"REJECTED".equals(receipt.status()));
        if (original.isEmpty()) {
            return;
        }
        var availability = receipts.availability(businessId, sale.branchId());
        if (!availability.enabled() || availability.blockedReason() != null) {
            receipts.correctionMissed(businessId, original.get(), availability.enabled() ? availability.blockedReason()
                    : "la facturaci\u00f3n electr\u00f3nica est\u00e1 apagada.");
            return;
        }
        var whole = !returnedBefore && total == original.get().payableCents();
        var reasonCode = kind == ReturnKind.VOID ? "01" : whole ? "06" : "07";
        var lines = takings.stream().map(taking -> new ElectronicReceipts.Line(taking.line().productId(), taking.line().productName(),
                taking.quantity(), Math.round(taking.amountCents() * (double) ONE / taking.quantity()), taking.amountCents())).toList();
        receipts.issue(businessId, new ElectronicReceipts.IssueRequest(ElectronicReceipts.Kind.CREDIT_NOTE, "RETURN", returnId, sale.branchId(),
                context.personId(), null, null, lines, original.get().id(), reasonCode, reason));
    }

    private static long share(long amount, long part, long whole) {
        if (whole == 0) {
            return 0;
        }
        return BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(part)).divide(BigDecimal.valueOf(whole), 0, RoundingMode.HALF_UP).longValueExact();
    }
}
