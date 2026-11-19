package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.SaleStock.Sellable;
import com.businessplatform.inventory.SaleStock.Variant;
import com.businessplatform.inventory.SaleStock.Withdrawal;
import com.businessplatform.inventory.SaleStock.Withdrawn;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.SaleStore.NewLine;
import com.businessplatform.sales.application.port.SaleStore.NewPayment;
import com.businessplatform.sales.application.port.SaleStore.NewSale;
import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.PaymentRequest;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.sales.domain.SaleModels.SaleRequest;
import com.businessplatform.sales.domain.SaleModels.SaleSettings;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;

/** Registers a sale completely or not at all. Prices always come from the catalog, never the browser. */
@Service
public class SaleUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private final SaleStore store;
    private final SaleStock stock;
    private final Clock clock;

    public SaleUseCases(SaleStore store, SaleStock stock, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.clock = clock;
    }

    /** The details shared by every line of one sale. */
    private record Checkout(UUID businessId, UUID saleId, UUID branchId, LocalDate today, boolean allowShortage, AccessContext context) {}

    public SaleDetail sell(AccessContext context, SaleRequest request) {
        if (!context.allows(Permission.SALES_SELL, request.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (!store.branchExists(businessId, request.branchId())) {
                throw DomainException.notFound();
            }
            var checkout = new Checkout(
                    businessId, UUID.randomUUID(), request.branchId(), LocalDate.now(clock.withZone(BUSINESS_ZONE)),
                    store.allowsSaleWithoutStock(businessId), context);
            var lines = prepareLines(checkout, request.lines());
            var subtotal = lines.stream().mapToLong(line -> SaleRules.lineTotal(line.listPriceCents(), line.quantity())).sum();
            var total = lines.stream().mapToLong(NewLine::totalCents).sum();
            var payment = paymentFor(request.payment(), total);
            store.save(businessId, new NewSale(
                    checkout.saleId(), store.nextNumber(businessId), request.branchId(), context.personId(), subtotal, subtotal - total, total, payment, lines));
            return store.find(businessId, checkout.saleId()).orElseThrow(DomainException::notFound);
        });
    }

    public SaleDetail detail(AccessContext context, UUID saleId) {
        var sale = store.find(context.businessId(), saleId).orElseThrow(DomainException::notFound);
        var visible = context.allows(Permission.SALES_SELL, sale.branchId(), sale.soldBy())
                || context.allows(Permission.REPORT_VIEW, sale.branchId(), sale.soldBy());
        if (!visible) {
            throw DomainException.notFound();
        }
        return sale;
    }

    public SaleSettings settings(AccessContext context) {
        return new SaleSettings(store.allowsSaleWithoutStock(context.businessId()));
    }

    public void changeSettings(AccessContext context, SaleSettings settings) {
        store.changeAllowSaleWithoutStock(context.businessId(), settings.allowSaleWithoutStock());
    }

    /** Products are always locked in the same order, so two sales can never block each other forever. */
    private List<NewLine> prepareLines(Checkout checkout, List<LineRequest> requests) {
        var prepared = new NewLine[requests.size()];
        IntStream.range(0, requests.size()).boxed()
                .sorted(Comparator.comparing(index -> requests.get(index).productId()))
                .forEach(index -> prepared[index] = prepareLine(checkout, requests.get(index)));
        return Arrays.asList(prepared);
    }

    private NewLine prepareLine(Checkout checkout, LineRequest request) {
        var product = stock.lockForSale(checkout.businessId(), request.productId()).orElseThrow(DomainException::notFound);
        requireSellable(product, request);
        var variant = variantOf(product, request.variantId());
        var presentation = product.presentations().stream()
                .filter(item -> item.id().equals(request.presentationId()))
                .findFirst()
                .orElseThrow(DomainException::notFound);
        if (request.seenPriceCents() != presentation.priceCents()) {
            throw new DomainException(Kind.CONFLICT, "PRICE_CHANGED", "El precio de %s cambió. Revisa la venta antes de cobrar.".formatted(product.name()));
        }
        var unitPrice = priceToCharge(checkout.context(), checkout.branchId(), presentation.priceCents(), request.unitPriceCents());
        var baseQuantity = SaleRules.baseQuantity(request.quantity(), presentation.factor(), product.wholeUnitsOnly());
        var withdrawn = product.service() ? new Withdrawn(0, 0) : stock.withdraw(checkout.businessId(), new Withdrawal(
                checkout.saleId(), product.id(), variant.id(), checkout.branchId(), baseQuantity, request.serials(), checkout.allowShortage(),
                checkout.today(), checkout.context().personId()));
        return new NewLine(
                UUID.randomUUID(), product.id(), variant.id(), product.name(), variant.name(), presentation.name(), presentation.factor(), request.quantity(),
                baseQuantity, presentation.priceCents(), unitPrice, SaleRules.lineTotal(unitPrice, request.quantity()), withdrawn.costCents(), withdrawn.shortage(),
                request.prescriptionVerified(), request.serials() == null ? List.of() : request.serials().stream().map(String::strip).distinct().toList());
    }

    private static void requireSellable(Sellable product, LineRequest request) {
        if (!product.active()) {
            throw new DomainException(Kind.CONFLICT, "PRODUCT_ARCHIVED", "%s ya no está a la venta.".formatted(product.name()));
        }
        if (product.requiresPrescription() && !request.prescriptionVerified()) {
            throw new DomainException(Kind.UNPROCESSABLE, "PRESCRIPTION_REQUIRED", "Confirma que revisaste la receta de %s.".formatted(product.name()));
        }
    }

    private static Variant variantOf(Sellable product, UUID requested) {
        if (requested == null) {
            if (product.variants().size() > 1) {
                throw new DomainException(Kind.UNPROCESSABLE, "VARIANT_REQUIRED", "Elige la variante de %s.".formatted(product.name()));
            }
            return product.variants().getFirst();
        }
        return product.variants().stream().filter(item -> item.id().equals(requested)).findFirst().orElseThrow(DomainException::notFound);
    }

    /** A price can only go down, and only as far as the role of the person selling allows. */
    private static long priceToCharge(AccessContext context, UUID branchId, long listPrice, Long requested) {
        if (requested == null || requested == listPrice) {
            return listPrice;
        }
        if (requested < 0 || requested > listPrice) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PRICE", "El precio solo se puede rebajar.");
        }
        var allowed = context.allows(Permission.DISCOUNT_APPLY, branchId, context.personId())
                && context.withinLimit(LimitKey.DISCOUNT_PERCENT, SaleRules.discountPercent(listPrice, requested));
        if (!allowed) {
            throw new DomainException(Kind.FORBIDDEN, "DISCOUNT_LIMIT_EXCEEDED", "Este descuento supera el límite de tu rol.");
        }
        return requested;
    }

    private static NewPayment paymentFor(PaymentRequest payment, long total) {
        if (payment.method() != PaymentMethod.CASH) {
            return new NewPayment(payment.method(), total, null, 0);
        }
        var tendered = payment.tenderedCents() == null ? total : payment.tenderedCents();
        if (tendered < total) {
            throw new DomainException(Kind.UNPROCESSABLE, "INSUFFICIENT_CASH", "El monto recibido no alcanza.");
        }
        return new NewPayment(PaymentMethod.CASH, total, tendered, tendered - total);
    }
}
