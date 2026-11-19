package com.businessplatform.purchase.application;

import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.cash.SaleCash.SupplierPayment;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.common.PartyFields;
import com.businessplatform.inventory.PurchaseStock;
import com.businessplatform.inventory.PurchaseStock.PriceChange;
import com.businessplatform.inventory.PurchaseStock.Receipt;
import com.businessplatform.purchase.application.port.PurchaseStore;
import com.businessplatform.purchase.application.port.PurchaseStore.NewLine;
import com.businessplatform.purchase.application.port.PurchaseStore.NewPurchase;
import com.businessplatform.purchase.domain.PurchaseModels.DocumentType;
import com.businessplatform.purchase.domain.PurchaseModels.LineDraft;
import com.businessplatform.purchase.domain.PurchaseModels.Payable;
import com.businessplatform.purchase.domain.PurchaseModels.PurchasePaymentDraft;
import com.businessplatform.purchase.domain.PurchaseModels.SupplierPaymentResult;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseDetail;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseDraft;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseSettings;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseSummary;
import com.businessplatform.purchase.domain.PurchaseRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Registers a purchase completely or not at all: the stock and its cost, what was paid, what is owed and any price the
 * person accepted. Nothing registered is ever edited.
 */
@Service
public class PurchaseUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final int NOTE_MAX = 200;
    private static final int LIST_LIMIT = 100;

    private final PurchaseStore store;
    private final PurchaseStock stock;
    private final SaleCash cash;
    private final Clock clock;

    public PurchaseUseCases(PurchaseStore store, PurchaseStock stock, SaleCash cash, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.cash = cash;
        this.clock = clock;
    }

    public PurchaseDetail register(AccessContext context, PurchaseDraft draft) {
        var branchId = draft.branchId();
        if (!context.allows(Permission.PURCHASE_REGISTER, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var priceChanges = draft.priceChanges() == null ? List.<com.businessplatform.purchase.domain.PurchaseModels.PriceChangeDraft>of() : draft.priceChanges();
        if (!priceChanges.isEmpty() && !context.has(Permission.PRICE_CHANGE)) {
            throw DomainException.forbidden();
        }
        var payment = cleanPayment(context, branchId, draft.payment());
        var today = today();
        var purchasedOn = draft.purchasedOn() == null ? today : draft.purchasedOn();
        if (purchasedOn.isAfter(today)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PURCHASE_DATE", "La fecha de compra no puede ser futura.");
        }
        var total = draft.lines().stream().mapToLong(LineDraft::totalCents).sum();
        if (draft.lines().stream().anyMatch(line -> line.totalCents() < 0)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_COST", "El costo no puede ser negativo.");
        }
        var paid = payment == null ? 0 : payment.amountCents();
        if (paid > total) {
            throw paymentTooHigh();
        }
        var owed = total - paid;
        var dueOn = owed > 0 ? requireDue(draft, purchasedOn) : null;
        var document = PurchaseRules.cleanDocument(draft.document());
        var note = PartyFields.note(draft.note(), NOTE_MAX);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (!store.branchExists(businessId, branchId)) {
                throw DomainException.notFound();
            }
            if (draft.supplierId() != null && !store.lockSupplier(businessId, draft.supplierId())) {
                throw DomainException.notFound();
            }
            var recoversTax = document != null && document.type() == DocumentType.INVOICE && store.usesTaxCredit(businessId);
            var taxes = draft.lines().stream().mapToLong(line -> recoversTax ? PurchaseRules.includedTax(line.totalCents()) : 0).toArray();
            var purchaseId = UUID.randomUUID();
            var inserted = store.insertPurchase(businessId, new NewPurchase(
                    purchaseId, store.nextNumber(businessId), draft.supplierId(), branchId, purchasedOn, document, total, java.util.Arrays.stream(taxes).sum(),
                    dueOn, note, context.personId()));
            if (!inserted) {
                throw new DomainException(Kind.CONFLICT, "PURCHASE_DOCUMENT_TAKEN", "Este comprobante del proveedor ya está registrado.");
            }
            for (var position = 0; position < draft.lines().size(); position++) {
                var line = draft.lines().get(position);
                var cost = line.totalCents() - taxes[position];
                var received = stock.receive(businessId, new Receipt(
                        purchaseId, line.productId(), line.variantId(), line.presentationId(), branchId, line.quantity(), cost, line.lotCode(), line.expiresOn(),
                        line.serials(), context.personId()));
                store.insertLine(businessId, purchaseId, position, new NewLine(
                        received.productId(), received.variantId(), line.presentationId(), received.productName(), received.presentationName(), line.quantity(),
                        received.baseQuantity(), line.totalCents(), cost));
            }
            if (payment != null) {
                pay(businessId, purchaseId, branchId, payment, context.personId());
            }
            for (var change : priceChanges) {
                stock.changePrice(businessId, new PriceChange(
                        change.productId(), change.presentationId(), change.seenPriceCents(), change.newPriceCents(), context.personId()));
            }
            store.recordEvent(businessId, context.personId(), "purchase.registered", "purchase", purchaseId);
            return store.findPurchase(businessId, purchaseId).orElseThrow(DomainException::notFound);
        });
    }

    /** A later payment never goes past what is owed. Cash from the drawer leaves the branch's register. */
    public SupplierPaymentResult payLater(AccessContext context, UUID purchaseId, UUID branchId, PurchasePaymentDraft draft) {
        if (!context.allows(Permission.PURCHASE_REGISTER, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var payment = cleanPayment(context, branchId, draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (!store.branchExists(businessId, branchId)) {
                throw DomainException.notFound();
            }
            var owed = store.lockPurchase(businessId, purchaseId).orElseThrow(DomainException::notFound);
            if (!context.allows(Permission.PURCHASE_REGISTER, owed.branchId(), context.personId())) {
                throw DomainException.notFound();
            }
            var remaining = owed.totalCents() - owed.paidCents();
            if (payment.amountCents() > remaining) {
                throw paymentTooHigh();
            }
            var paymentId = pay(businessId, purchaseId, branchId, payment, context.personId());
            return new SupplierPaymentResult(paymentId, remaining - payment.amountCents());
        });
    }

    /** A role limited to some branches never learns about the purchases of the others. */
    public PurchaseDetail detail(AccessContext context, UUID purchaseId) {
        var purchase = store.findPurchase(context.businessId(), purchaseId).orElseThrow(DomainException::notFound);
        if (!seesBranch(context, purchase.branchId())) {
            throw DomainException.notFound();
        }
        return purchase;
    }

    public List<PurchaseSummary> branchPurchases(AccessContext context, UUID branchId) {
        if (!seesBranch(context, branchId)) {
            throw DomainException.forbidden();
        }
        return store.branchPurchases(context.businessId(), branchId, LIST_LIMIT);
    }

    public List<Payable> payables(AccessContext context) {
        requireView(context);
        return store.payables(context.businessId(), today()).stream().filter(payable -> seesBranch(context, payable.branchId())).toList();
    }

    private static boolean seesBranch(AccessContext context, UUID branchId) {
        var me = context.personId();
        return context.allows(Permission.PURCHASE_VIEW, branchId, me) || context.allows(Permission.PURCHASE_REGISTER, branchId, me);
    }

    public PurchaseSettings settings(AccessContext context) {
        requireView(context);
        return new PurchaseSettings(store.usesTaxCredit(context.businessId()));
    }

    public void changeSettings(AccessContext context, PurchaseSettings settings) {
        if (!context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        store.changeSettings(context.businessId(), settings.usesTaxCredit());
    }

    private UUID pay(UUID businessId, UUID purchaseId, UUID branchId, PurchasePaymentDraft payment, UUID actorId) {
        var paymentId = store.insertPayment(businessId, purchaseId, branchId, payment, actorId);
        if (payment.fromRegister()) {
            cash.recordSupplierPayment(businessId, new SupplierPayment(paymentId, branchId, actorId, payment.amountCents()));
        }
        return paymentId;
    }

    /** Taking cash from the drawer also needs permission to work the register. */
    private static PurchasePaymentDraft cleanPayment(AccessContext context, UUID branchId, PurchasePaymentDraft payment) {
        if (payment == null || payment.amountCents() == 0) {
            return null;
        }
        if (payment.method() == null || payment.amountCents() < 0) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PAYMENT", "Revisa el pago.");
        }
        if (payment.fromRegister()) {
            if (payment.method() != Method.CASH) {
                throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PAYMENT", "Solo el efectivo sale de la caja.");
            }
            if (!context.allows(Permission.CASH_OPERATE, branchId, context.personId())) {
                throw DomainException.forbidden();
            }
        }
        return new PurchasePaymentDraft(payment.method(), payment.amountCents(), payment.fromRegister(), PartyFields.note(payment.note(), NOTE_MAX));
    }

    private static LocalDate requireDue(PurchaseDraft draft, LocalDate purchasedOn) {
        if (draft.supplierId() == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "SUPPLIER_REQUIRED", "Para comprar al crédito elige al proveedor.");
        }
        if (draft.dueOn() == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "DUE_DATE_REQUIRED", "Indica hasta cuándo hay que pagar.");
        }
        if (draft.dueOn().isBefore(purchasedOn)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_DUE_DATE", "El vencimiento no puede ser antes de la compra.");
        }
        return draft.dueOn();
    }

    private static void requireView(AccessContext context) {
        if (!context.has(Permission.PURCHASE_VIEW) && !context.has(Permission.PURCHASE_REGISTER)) {
            throw DomainException.forbidden();
        }
    }

    private static DomainException paymentTooHigh() {
        return new DomainException(Kind.UNPROCESSABLE, "PAYMENT_EXCEEDS_DEBT", "El pago no puede ser mayor que lo que se debe.");
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }
}
