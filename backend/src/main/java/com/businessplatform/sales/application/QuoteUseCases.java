package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.sales.application.port.QuoteStore;
import com.businessplatform.sales.application.port.QuoteStore.NewQuote;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.domain.QuoteModels.QuoteBuyer;
import com.businessplatform.sales.domain.QuoteModels.QuoteDetail;
import com.businessplatform.sales.domain.QuoteModels.QuoteLineView;
import com.businessplatform.sales.domain.QuoteModels.QuoteRequest;
import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import com.businessplatform.sales.domain.QuoteModels.QuoteSummary;
import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import com.businessplatform.wholesale.WholesalePricing;
import com.businessplatform.wholesale.WholesalePricing.SalePricing;
import com.businessplatform.wholesale.WholesaleRules;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;

/**
 * Quotes are priced like a sale, with the same wholesale prices, and take nothing from stock. They need the WHOLESALE
 * extra. Whoever can quote or sell in a branch sees that branch's quotes, so the cashier can turn them into a sale.
 */
@Service
public class QuoteUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final int LIST_LIMIT = 100;

    private final QuoteStore quotes;
    private final SaleStore sales;
    private final SaleStock stock;
    private final WholesalePricing wholesale;
    private final Clock clock;

    public QuoteUseCases(QuoteStore quotes, SaleStore sales, SaleStock stock, WholesalePricing wholesale, Clock clock) {
        this.quotes = quotes;
        this.sales = sales;
        this.stock = stock;
        this.wholesale = wholesale;
        this.clock = clock;
    }

    public QuoteDetail create(AccessContext context, QuoteRequest request) {
        if (!context.allows(Permission.QUOTES_CREATE, request.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        return quotes.inTransaction(businessId, () -> {
            if (!sales.branchExists(businessId, request.branchId())) {
                throw DomainException.notFound();
            }
            var pricing = wholesale.forSale(businessId, request.customerId());
            if (!pricing.enabled()) {
                throw extraRequired();
            }
            // Products are always locked in the same order, as a sale does, so the two never block each other forever.
            var requests = request.lines();
            var priced = new QuoteLineView[requests.size()];
            IntStream.range(0, requests.size()).boxed()
                    .sorted(Comparator.comparing(index -> requests.get(index).productId(), Comparator.nullsLast(Comparator.naturalOrder())))
                    .forEach(index -> priced[index] = price(businessId, pricing, requests.get(index)));
            var lines = Arrays.asList(priced);
            var today = today();
            var id = UUID.randomUUID();
            quotes.insert(businessId, new NewQuote(
                    id, quotes.nextNumber(businessId), request.branchId(), request.customerId(), request.customerId() == null ? cleaned(request.buyer()) : null,
                    today.plusDays(quotes.validDays(businessId)), lines.stream().mapToLong(QuoteLineView::totalCents).sum(), context.personId(), lines));
            return quotes.find(businessId, id, today).orElseThrow(DomainException::notFound);
        });
    }

    public List<QuoteSummary> search(AccessContext context, QuoteStatus status, String text) {
        requireEnabled(context);
        return quotes.search(context.businessId(), status, text, today(), LIST_LIMIT).stream()
                .filter(quote -> visible(context, quote.branchId()))
                .toList();
    }

    public QuoteDetail detail(AccessContext context, UUID quoteId) {
        requireEnabled(context);
        var quote = quotes.find(context.businessId(), quoteId, today()).orElseThrow(DomainException::notFound);
        if (!visible(context, quote.branchId())) {
            throw DomainException.notFound();
        }
        return quote;
    }

    public QuoteDetail voidQuote(AccessContext context, UUID quoteId) {
        requireEnabled(context);
        var businessId = context.businessId();
        return quotes.inTransaction(businessId, () -> {
            var quote = quotes.lock(businessId, quoteId, today()).orElseThrow(DomainException::notFound);
            if (!visible(context, quote.branchId())) {
                throw DomainException.notFound();
            }
            if (!context.allows(Permission.QUOTES_CREATE, quote.branchId(), context.personId())) {
                throw DomainException.forbidden();
            }
            if (!quotes.markVoided(businessId, quoteId)) {
                throw notOpen();
            }
            return quotes.find(businessId, quoteId, today()).orElseThrow(DomainException::notFound);
        });
    }

    /** A new quote with the same products, quantities and buyer, at today's prices. */
    public QuoteDetail duplicate(AccessContext context, UUID quoteId) {
        var quote = detail(context, quoteId);
        var lines = quote.lines().stream()
                .map(line -> new LineRequest(line.productId(), line.variantId(), line.presentationId(), line.quantity(), null, null, List.of(), false, null, null))
                .toList();
        return create(context, new QuoteRequest(quote.branchId(), quote.customerId(), quote.buyer(), lines));
    }

    private QuoteLineView price(UUID businessId, SalePricing pricing, LineRequest line) {
        if (line.misc() != null || line.productId() == null || line.presentationId() == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_LINE", "Revisa los productos de la proforma.");
        }
        var product = stock.lockForSale(businessId, line.productId()).orElseThrow(DomainException::notFound);
        if (!product.active()) {
            throw new DomainException(Kind.CONFLICT, "PRODUCT_ARCHIVED", "%s ya no está a la venta.".formatted(product.name()));
        }
        var variant = SaleUseCases.variantOf(product, line.variantId());
        var presentation = product.presentations().stream()
                .filter(item -> item.id().equals(line.presentationId()))
                .findFirst()
                .orElseThrow(DomainException::notFound);
        SaleRules.baseQuantity(line.quantity(), presentation.factor(), product.wholeUnitsOnly());
        var normal = presentation.priceCents();
        var best = WholesaleRules.bestPrice(normal, presentation.id(), wholesale.tiers(businessId, presentation.id()), line.quantity(), pricing.type());
        if (line.seenPriceCents() != null && line.seenPriceCents() != best.priceCents()) {
            throw new DomainException(Kind.CONFLICT, "PRICE_CHANGED", "El precio de %s cambió. Revisa la proforma.".formatted(product.name()));
        }
        // A quote offers the business's own prices: discounts by hand are agreed at the counter, when it turns into a sale.
        if (line.unitPriceCents() != null && line.unitPriceCents() != best.priceCents()) {
            throw new DomainException(Kind.UNPROCESSABLE, "QUOTE_DISCOUNT", "La proforma usa los precios del negocio. El descuento se hace al cobrar.");
        }
        return new QuoteLineView(
                product.id(), variant.id(), presentation.id(), product.name(), variant.name(), presentation.name(), line.quantity(), normal, best.priceCents(),
                SaleRules.lineTotal(best.priceCents(), line.quantity()), best.source());
    }

    private static QuoteBuyer cleaned(QuoteBuyer buyer) {
        if (buyer == null) {
            return null;
        }
        var cleaned = new QuoteBuyer(blankToNull(buyer.firstNames()), blankToNull(buyer.paternalSurname()), blankToNull(buyer.maternalSurname()),
                blankToNull(buyer.phone()));
        return cleaned.firstNames() == null && cleaned.phone() == null ? null : cleaned;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private void requireEnabled(AccessContext context) {
        if (!wholesale.forSale(context.businessId(), null).enabled()) {
            throw extraRequired();
        }
    }

    private static boolean visible(AccessContext context, UUID branchId) {
        return context.allows(Permission.QUOTES_CREATE, branchId, context.personId()) || context.allows(Permission.SALES_SELL, branchId, context.personId());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    static DomainException notOpen() {
        return new DomainException(Kind.CONFLICT, "QUOTE_NOT_OPEN", "Esta proforma ya se convirtió en venta o se anuló.");
    }

    static DomainException extraRequired() {
        return new DomainException(Kind.FORBIDDEN, "EXTRA_REQUIRED", "Los precios por mayor y las proformas son un extra. Actívalo en tu plan para usarlo.");
    }
}
