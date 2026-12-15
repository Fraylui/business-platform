package com.businessplatform.sales.application;

import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.SaleCash.SaleIncome;
import com.businessplatform.commission.SaleCommissions;
import com.businessplatform.commission.SaleCommissions.SoldLine;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.customer.CustomerCredit;
import com.businessplatform.customer.CustomerCredit.Charge;
import com.businessplatform.customer.CustomerDirectory;
import com.businessplatform.einvoice.ElectronicReceipts;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.inventory.SaleCatalog;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.SaleStock.Sellable;
import com.businessplatform.inventory.SaleStock.Variant;
import com.businessplatform.inventory.SaleStock.Withdrawal;
import com.businessplatform.inventory.SaleStock.Withdrawn;
import com.businessplatform.sales.application.port.QuoteStore;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.SaleStore.NewLine;
import com.businessplatform.sales.application.port.SaleStore.NewPayment;
import com.businessplatform.sales.application.port.SaleStore.NewSale;
import com.businessplatform.sales.domain.QuoteModels.QuoteDetail;
import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import com.businessplatform.sales.domain.QuoteRules;
import com.businessplatform.sales.domain.SaleModels.CatalogFilter;
import com.businessplatform.sales.domain.SaleModels.CreditRequest;
import com.businessplatform.sales.domain.SaleModels.DaySales;
import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleModels.OfflineOrigin;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.ReceiptChoice;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.sales.domain.SaleModels.SaleRequest;
import com.businessplatform.sales.domain.SaleModels.SaleSettings;
import com.businessplatform.sales.domain.SaleModels.ShortageView;
import com.businessplatform.sales.domain.SaleModels.UnregisteredItem;
import com.businessplatform.sales.domain.SaleModels.WalletPending;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import com.businessplatform.wholesale.WholesaleModels.PricedLine;
import com.businessplatform.wholesale.WholesalePricing;
import com.businessplatform.wholesale.WholesalePricing.SalePricing;
import com.businessplatform.wholesale.WholesaleRules;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;

/** Registers a sale completely or not at all. Prices always come from the catalog, never the browser. */
@Service
public class SaleUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final int FREQUENT_PRODUCTS = 12;
    private static final int CATALOG_PAGE = 30;
    private static final int SNAPSHOT_LIMIT = 5_000;
    private static final int DAY_LIMIT = 500;
    /** Compared with permissions that only reach one's own records, so it never matches a real person. */
    private static final UUID SOMEONE_ELSE = new UUID(0, 0);
    private static final long ONE = 1_000;
    private static final int MISC_NAME_MAX = 80;
    private static final String MISC_VARIANT = "Única";
    private static final String MISC_PRESENTATION = "Unidad";

    private final SaleStore store;
    private final SaleStock stock;
    private final SaleCash cash;
    private final SaleCatalog catalog;
    private final CustomerCredit credit;
    private final CustomerDirectory customers;
    private final SaleCommissions commissions;
    private final Clock clock;
    private final BusinessEvents events;
    private final ElectronicReceipts receipts;
    private final WholesalePricing wholesale;
    private final QuoteStore quotes;

    public SaleUseCases(
            SaleStore store, SaleStock stock, SaleCash cash, SaleCatalog catalog, CustomerCredit credit, SaleCommissions commissions, Clock clock, BusinessEvents events,
            ElectronicReceipts receipts, CustomerDirectory customers, WholesalePricing wholesale, QuoteStore quotes) {
        this.customers = customers;
        this.wholesale = wholesale;
        this.quotes = quotes;
        this.events = events;
        this.receipts = receipts;
        this.store = store;
        this.stock = stock;
        this.cash = cash;
        this.catalog = catalog;
        this.credit = credit;
        this.commissions = commissions;
        this.clock = clock;
    }

    /** The details shared by every line of one sale. */
    /** One operation taking goods: a sale, or a layaway holding them aside. */
    record Checkout(
            UUID businessId,
            UUID saleId,
            UUID branchId,
            LocalDate today,
            boolean allowShortage,
            AccessContext context,
            SaleStock.Purpose purpose,
            OfflineOrigin offline,
            AtomicBoolean priceChanged,
            SalePricing pricing,
            Map<List<UUID>, Long> quoted) {

        /** Layaways and agreed lines keep the normal price. */
        Checkout(UUID businessId, UUID saleId, UUID branchId, LocalDate today, boolean allowShortage, AccessContext context, SaleStock.Purpose purpose) {
            this(businessId, saleId, branchId, today, allowShortage, context, purpose, null, new AtomicBoolean(), SalePricing.NORMAL, Map.of());
        }

        /** The price a valid quote promised for this presentation and variant, or null. */
        Long quotedPrice(UUID presentationId, UUID variantId) {
            return quoted.get(List.of(presentationId, variantId));
        }
    }

    /** How far back the price a device saw may come from, to accept a sale made before a price change. */
    private static final Duration PRICE_MEMORY = Duration.ofDays(7);

    /** A sale kept on a device longer than this is not taken automatically: the owner records it by hand. */
    private static final Duration OFFLINE_MAX_AGE = Duration.ofDays(7);

    public SaleDetail sell(AccessContext context, SaleRequest request) {
        if (!context.allows(Permission.SALES_SELL, request.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        var offline = request.offline();
        return store.inTransaction(businessId, () -> {
            if (!store.branchExists(businessId, request.branchId())) {
                throw DomainException.notFound();
            }
            if (offline != null) {
                var recorded = store.findByOfflineRef(businessId, offline.ref());
                if (recorded.isPresent()) {
                    if (!recorded.get().soldBy().equals(context.personId())) {
                        throw new DomainException(Kind.CONFLICT, "OFFLINE_REF_TAKEN", "Otra venta ya usa la referencia %s.".formatted(offline.ref()));
                    }
                    return recorded.get();
                }
            }
            var settings = store.settings(businessId);
            var soldAt = offline == null ? null : soldAtOf(offline, settings, request);
            var day = soldAt == null ? LocalDate.now(clock.withZone(BUSINESS_ZONE)) : LocalDate.ofInstant(soldAt, BUSINESS_ZONE);
            var quote = request.quoteId() == null ? null : openQuote(businessId, request.quoteId());
            var saleCustomer = request.customerId() != null ? request.customerId() : quote == null ? null : quote.customerId();
            var pricing = wholesale.forSale(businessId, saleCustomer);
            if (quote != null && !pricing.enabled()) {
                throw QuoteUseCases.extraRequired();
            }
            // Credit without a customer of its own is lent to the customer the sale is for.
            var creditRequest = request.credit() == null || request.credit().customerId() != null ? request.credit()
                    : new CreditRequest(saleCustomer, request.credit().amountCents());
            // The goods of a sale made without internet already left the shelf, so a shortage never stops it.
            var checkout = new Checkout(
                    businessId, UUID.randomUUID(), request.branchId(), day, offline != null || settings.allowSaleWithoutStock(), context, SaleStock.Purpose.SALE,
                    offline == null ? null : new OfflineOrigin(offline.ref(), soldAt), new AtomicBoolean(), pricing, quotedPrices(quote));
            var lines = prepareLines(checkout, request.lines());
            var subtotal = lines.stream().mapToLong(line -> SaleRules.lineTotal(line.listPriceCents(), line.quantity())).sum();
            var total = lines.stream().mapToLong(NewLine::totalCents).sum();
            var lent = creditRequest == null ? 0 : lend(checkout, creditRequest, total);
            var customerId = saleCustomer != null ? saleCustomer : lent > 0 ? creditRequest.customerId() : null;
            // Nobody could check the phone for a wallet payment made without internet: it waits to be confirmed.
            var paid = offline == null ? request.payment() : new SalePayment(request.payment().method(), request.payment().tenderedCents(), false);
            var payment = paymentFor(paid, total - lent);
            store.save(businessId, new NewSale(
                    checkout.saleId(), store.nextNumber(businessId), request.branchId(), context.personId(), subtotal, subtotal - total, total, payment, lines,
                    soldAt, offline == null ? null : offline.ref(), checkout.priceChanged().get(), customerId, request.quoteId()));
            if (quote != null && !quotes.markConverted(businessId, quote.id(), checkout.saleId())) {
                throw QuoteUseCases.notOpen();
            }
            recordCommissions(businessId, request.branchId(), context.personId(), lines);
            if (lent > 0) {
                credit.charge(businessId, new Charge(checkout.saleId(), creditRequest.customerId(), request.branchId(), lent, context.personId()));
            }
            if (payment.amountCents() > 0) {
                cash.recordSale(businessId, new SaleIncome(
                        checkout.saleId(), request.branchId(), context.personId(), SaleCash.Method.valueOf(payment.method().name()), payment.amountCents(),
                        offline == null ? null : day));
            }
            // Amounts and counts only: a consumer that needs the customer or the lines reads them by the sale id.
            events.publish(businessId, new NewEvent(
                    "sale.completed", "sale", checkout.saleId(), context.personId(), request.branchId(),
                    Map.of("totalCents", total, "lines", lines.size(), "method", payment.method().name(), "creditCents", lent, "offline", offline != null)));
            // Issued last, inside the same transaction: if anything above fails, no number is taken.
            var issued = request.receipt() == null ? null : issueReceipt(checkout, request.receipt(), soldAt, lines, lent, customerId);
            return store.find(businessId, checkout.saleId()).orElseThrow(DomainException::notFound).withReceipt(issued);
        });
    }

    private ElectronicReceipts.IssuedReceipt issueReceipt(Checkout checkout, ReceiptChoice choice, Instant soldAt, List<NewLine> lines, long lentCents,
                                                          UUID saleCustomerId) {
        if (choice.kind() == null || choice.kind() == ElectronicReceipts.Kind.CREDIT_NOTE) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_RECEIPT_KIND", "Elige boleta o factura.");
        }
        // A customer of the list is named as the list knows them; otherwise the customer the sale is for, unless another buyer was typed.
        var customerId = choice.customerId() != null ? choice.customerId() : choice.buyer() == null ? saleCustomerId : null;
        var buyer = choice.buyer();
        if (customerId != null) {
            var known = customers.buyer(checkout.businessId(), customerId, choice.kind() == ElectronicReceipts.Kind.INVOICE);
            buyer = new ElectronicReceipts.Buyer(known.documentType(), known.documentNumber(), known.name());
        }
        var receiptLines = lines.stream().map(line -> new ElectronicReceipts.Line(line.productId(), SaleRules.receiptDescription(
                line.productName(), line.variantName(), line.presentationName(), line.factor()), line.quantity(), line.unitPriceCents(), line.totalCents())).toList();
        return receipts.issue(checkout.businessId(), new ElectronicReceipts.IssueRequest(choice.kind(), "SALE", checkout.saleId(), checkout.branchId(),
                checkout.context().personId(), soldAt, buyer, receiptLines, null, null, null, lentCents));
    }

    /** When a sale made without internet happened. A device ahead of time never records a sale in the future. */
    private Instant soldAtOf(OfflineOrigin offline, SaleSettings settings, SaleRequest request) {
        if (!settings.allowOfflineSale()) {
            throw new DomainException(Kind.CONFLICT, "OFFLINE_SALE_OFF", "Este negocio no vende sin internet.");
        }
        if (request.credit() != null) {
            throw new DomainException(Kind.UNPROCESSABLE, "CREDIT_NEEDS_CONNECTION", "El fiado necesita internet para revisar el límite del cliente.");
        }
        var now = clock.instant();
        if (offline.soldAt().isBefore(now.minus(OFFLINE_MAX_AGE))) {
            throw new DomainException(
                    Kind.UNPROCESSABLE, "OFFLINE_SALE_TOO_OLD", "Esta venta tiene más de 7 días en el equipo. Regístrala a mano en el mostrador.");
        }
        return offline.soldAt().isAfter(now) ? now : offline.soldAt();
    }

    /**
     * A line whose product, presentation, quantity and price were agreed earlier. {@code listPriceCents} is the normal price
     * at that moment; {@code attendedBy} is who did the work, when known.
     */
    public record AgreedLine(
            UUID productId, UUID variantId, UUID presentationId, long quantity, long listPriceCents, long unitPriceCents, List<String> serials, UUID attendedBy,
            UUID stockOperationId, long stockCostCents, List<AgreedPart> parts) {

        /** {@code stockOperationId} names the operation that already took the goods, as a dish sent to the kitchen; null takes them now. */
        public AgreedLine(
                UUID productId, UUID variantId, UUID presentationId, long quantity, long listPriceCents, long unitPriceCents, List<String> serials,
                UUID attendedBy, UUID stockOperationId, long stockCostCents) {
            this(productId, variantId, presentationId, quantity, listPriceCents, unitPriceCents, serials, attendedBy, stockOperationId, stockCostCents, List.of());
        }

        public AgreedLine(
                UUID productId, UUID variantId, UUID presentationId, long quantity, long listPriceCents, long unitPriceCents, List<String> serials,
                UUID attendedBy) {
            this(productId, variantId, presentationId, quantity, listPriceCents, unitPriceCents, serials, attendedBy, null, 0);
        }
    }

    /**
     * Goods that go out with a line without being lines of the sale, as the options of a menu: the line's cost adds theirs.
     * {@code baseQuantity} is in thousandths of the base unit; {@code stockTaken} means the kitchen already took them, at {@code stockCostCents}.
     */
    public record AgreedPart(UUID productId, UUID variantId, long baseQuantity, boolean stockTaken, long stockCostCents) {}

    /** What a quote offers for one line: the same checks as a sale, without taking anything from stock. */
    public record QuotedLine(
            UUID productId,
            UUID variantId,
            UUID presentationId,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            long listPriceCents,
            long unitPriceCents,
            long totalCents,
            List<String> serials,
            UUID attendedBy) {}

    /** Checks each line like a sale would, at today's price and within the person's discount, and takes nothing from stock. */
    List<QuotedLine> quote(AccessContext context, UUID branchId, List<LineRequest> requests) {
        var businessId = context.businessId();
        return requests.stream().map(request -> {
            if (request.misc() != null || request.productId() == null || request.presentationId() == null || request.seenPriceCents() == null) {
                throw invalidLine();
            }
            var product = stock.lockForSale(businessId, request.productId()).orElseThrow(DomainException::notFound);
            requireSellable(product, request);
            if (product.requiresPrescription()) {
                throw new DomainException(Kind.UNPROCESSABLE, "PRESCRIPTION_REQUIRED", "%s se vende en el mostrador con receta.".formatted(product.name()));
            }
            if (request.attendedBy() != null && !store.activeStaff(businessId, request.attendedBy())) {
                throw new DomainException(Kind.UNPROCESSABLE, "ATTENDANT_NOT_FOUND", "Elige a una persona del equipo.");
            }
            var variant = variantOf(product, request.variantId());
            var presentation = product.presentations().stream()
                    .filter(item -> item.id().equals(request.presentationId()))
                    .findFirst()
                    .orElseThrow(DomainException::notFound);
            if (request.seenPriceCents() != presentation.priceCents()) {
                throw new DomainException(Kind.CONFLICT, "PRICE_CHANGED", "El precio de %s cambió. Revisa antes de presupuestar.".formatted(product.name()));
            }
            SaleRules.baseQuantity(request.quantity(), presentation.factor(), product.wholeUnitsOnly());
            var unitPrice = priceToCharge(context, branchId, presentation.priceCents(), request.unitPriceCents());
            return new QuotedLine(
                    product.id(), variant.id(), presentation.id(), product.name(), variant.name(), presentation.name(), request.quantity(), presentation.priceCents(),
                    unitPrice, SaleRules.lineTotal(unitPrice, request.quantity()),
                    request.serials() == null ? List.of() : request.serials().stream().map(String::strip).distinct().toList(), request.attendedBy());
        }).toList();
    }

    /**
     * Records as a sale what was agreed earlier, at its agreed prices. It must run inside the caller's transaction. With a
     * payment, the money is received now like any sale; without one it already entered the register, as a layaway's
     * installments, and {@code paidBy} names how.
     */
    SaleDetail recordAgreed(AccessContext context, UUID branchId, List<AgreedLine> agreed, SalePayment payment, PaymentMethod paidBy) {
        return recordAgreed(context, branchId, agreed, payment, paidBy, null);
    }

    /** Like {@link #recordAgreed(AccessContext, UUID, List, SalePayment, PaymentMethod)}, issuing the receipt the buyer asked for. */
    SaleDetail recordAgreed(AccessContext context, UUID branchId, List<AgreedLine> agreed, SalePayment payment, PaymentMethod paidBy, ReceiptChoice receipt) {
        var businessId = context.businessId();
        var allowShortage = payment != null && store.settings(businessId).allowSaleWithoutStock();
        var checkout = new Checkout(
                businessId, UUID.randomUUID(), branchId, LocalDate.now(clock.withZone(BUSINESS_ZONE)), allowShortage, context, SaleStock.Purpose.SALE);
        var prepared = new NewLine[agreed.size()];
        IntStream.range(0, agreed.size()).boxed()
                .sorted(Comparator.comparing(index -> agreed.get(index).productId()))
                .forEach(index -> prepared[index] = agreedLine(checkout, agreed.get(index)));
        var lines = Arrays.asList(prepared);
        var subtotal = lines.stream().mapToLong(line -> SaleRules.lineTotal(line.listPriceCents(), line.quantity())).sum();
        var total = lines.stream().mapToLong(NewLine::totalCents).sum();
        var newPayment = payment == null
                ? new NewPayment(paidBy, total, paidBy == PaymentMethod.CASH ? Long.valueOf(total) : null, 0, true)
                : paymentFor(payment, total);
        store.save(businessId, new NewSale(
                checkout.saleId(), store.nextNumber(businessId), branchId, context.personId(), subtotal, subtotal - total, total, newPayment, lines));
        for (var index = 0; index < agreed.size(); index++) {
            if (agreed.get(index).stockOperationId() != null) {
                store.markStockOperation(businessId, lines.get(index).id(), agreed.get(index).stockOperationId());
            }
        }
        recordCommissions(businessId, branchId, context.personId(), lines);
        if (payment != null && newPayment.amountCents() > 0) {
            cash.recordSale(businessId, new SaleIncome(
                    checkout.saleId(), branchId, context.personId(), SaleCash.Method.valueOf(newPayment.method().name()), newPayment.amountCents()));
        }
        var issued = receipt == null ? null : issueReceipt(checkout, receipt, null, lines, 0, null);
        return store.find(businessId, checkout.saleId()).orElseThrow(DomainException::notFound).withReceipt(issued);
    }

    private NewLine agreedLine(Checkout checkout, AgreedLine line) {
        var product = stock.lockForSale(checkout.businessId(), line.productId()).orElseThrow(DomainException::notFound);
        if (product.controlled()) {
            throw new DomainException(
                    Kind.UNPROCESSABLE, "CONTROLLED_SALE_BLOCKED", "%s es un medicamento controlado. Su venta aún no está habilitada.".formatted(product.name()));
        }
        var variant = variantOf(product, line.variantId());
        var presentation = product.presentations().stream()
                .filter(item -> item.id().equals(line.presentationId()))
                .findFirst()
                .orElseThrow(DomainException::notFound);
        var baseQuantity = SaleRules.baseQuantity(line.quantity(), presentation.factor(), product.wholeUnitsOnly());
        var partsCost = 0L;
        for (var part : line.parts()) {
            partsCost += part.stockTaken() ? part.stockCostCents() : stock.withdraw(checkout.businessId(), new Withdrawal(
                    checkout.saleId(), part.productId(), part.variantId(), checkout.branchId(), part.baseQuantity(), List.of(), checkout.allowShortage(),
                    checkout.today(), checkout.context().personId(), SaleStock.Purpose.SALE)).costCents();
        }
        var withdrawn = product.service() ? new Withdrawn(partsCost, 0)
                : line.stockOperationId() != null ? new Withdrawn(line.stockCostCents(), 0)
                : stock.withdraw(checkout.businessId(), new Withdrawal(
                        checkout.saleId(), product.id(), variant.id(), checkout.branchId(), baseQuantity, line.serials(), checkout.allowShortage(), checkout.today(),
                        checkout.context().personId(), SaleStock.Purpose.SALE));
        var total = SaleRules.lineTotal(line.unitPriceCents(), line.quantity());
        return new NewLine(
                UUID.randomUUID(), product.id(), variant.id(), product.name(), variant.name(), presentation.name(), presentation.factor(), line.quantity(),
                baseQuantity, line.listPriceCents(), line.unitPriceCents(), total, withdrawn.costCents(), withdrawn.shortage(), false, line.serials(),
                line.attendedBy());
    }

    private void recordCommissions(UUID businessId, UUID branchId, UUID sellerId, List<NewLine> lines) {
        commissions.recordSale(businessId, branchId, sellerId, lines.stream()
                .map(line -> new SoldLine(
                        line.id(), line.productId(), line.quantity(), SaleRules.lineTotal(line.listPriceCents(), line.quantity()), line.totalCents(), line.attendedBy()))
                .toList());
    }

    public SaleDetail detail(AccessContext context, UUID saleId) {
        var sale = store.find(context.businessId(), saleId).orElseThrow(DomainException::notFound);
        var visible = context.allows(Permission.SALES_SELL, sale.branchId(), sale.soldBy())
                || context.allows(Permission.REPORT_VIEW, sale.branchId(), sale.soldBy());
        if (!visible) {
            throw DomainException.notFound();
        }
        return sale.withReceipt(receipts.forSource(context.businessId(), saleId).orElse(null));
    }

    /** Before anyone types, the counter shows what sells most. */
    public CatalogPage catalog(AccessContext context, CatalogFilter filter) {
        if (!context.allows(Permission.SALES_SELL, filter.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        if (!store.branchExists(businessId, filter.branchId())) {
            throw DomainException.notFound();
        }
        var today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (filter.showsFrequent()) {
            var frequent = store.frequentProducts(businessId, filter.branchId(), FREQUENT_PRODUCTS);
            if (!frequent.isEmpty()) {
                return new CatalogPage(catalog.byIds(businessId, filter.branchId(), frequent, today), true);
            }
        }
        var query = new SaleCatalog.Query(filter.branchId(), filter.text(), filter.lineName(), filter.brand(), today, CATALOG_PAGE);
        return new CatalogPage(catalog.search(businessId, query), false);
    }

    public record CatalogPage(List<SaleCatalog.Item> items, boolean frequent) {}

    /**
     * Every active product of the branch, as the counter sells them, for a device to keep and keep selling without internet.
     * It carries what blocks a sale (controlled medicines, expired lots) so the device blocks it too.
     */
    public List<SaleCatalog.Item> catalogSnapshot(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        if (!store.branchExists(businessId, branchId)) {
            throw DomainException.notFound();
        }
        var today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        return catalog.search(businessId, new SaleCatalog.Query(branchId, null, null, null, today, SNAPSHOT_LIMIT));
    }

    /**
     * Whoever sells sees the sales of their branch, so a ticket can be handed out again later. A role limited to its own
     * records only sees its own sales.
     */
    /** The branches, for a system reading sales through the public API. */
    public List<SaleStore.BranchName> branches(AccessContext context) {
        if (!context.has(Permission.REPORT_VIEW) && !context.has(Permission.SALES_SELL)) {
            throw DomainException.forbidden();
        }
        return store.branchNames(context.businessId());
    }

    public DaySales daySales(AccessContext context, UUID branchId, LocalDate requestedDay) {
        var me = context.personId();
        var sees = context.allows(Permission.SALES_SELL, branchId, me) || context.allows(Permission.REPORT_VIEW, branchId, me);
        if (!sees) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        if (!store.branchExists(businessId, branchId)) {
            throw DomainException.notFound();
        }
        var everyone = context.allows(Permission.SALES_SELL, branchId, SOMEONE_ELSE) || context.allows(Permission.REPORT_VIEW, branchId, SOMEONE_ELSE);
        var soldBy = everyone ? null : me;
        var day = requestedDay == null ? LocalDate.now(clock.withZone(BUSINESS_ZONE)) : requestedDay;
        var from = day.atStartOfDay(BUSINESS_ZONE).toInstant();
        var to = day.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        var withProfit = context.allows(Permission.COST_VIEW, branchId, me);
        var seesMoney = context.allows(Permission.CASH_VIEW, branchId, me) || context.allows(Permission.REPORT_VIEW, branchId, SOMEONE_ELSE);
        var summary = seesMoney ? store.summaryBetween(businessId, branchId, from, to, soldBy, withProfit) : null;
        return new DaySales(day, !everyone, summary, store.salesBetween(businessId, branchId, from, to, soldBy, DAY_LIMIT));
    }

    /** What was sold beyond the registered stock, for whoever adjusts stock or sees the branch's reports. */
    public List<ShortageView> pendingShortages(AccessContext context, UUID branchId) {
        var visible = context.allows(Permission.STOCK_ADJUST, branchId, context.personId()) || context.allows(Permission.REPORT_VIEW, branchId, SOMEONE_ELSE);
        if (!visible) {
            throw DomainException.forbidden();
        }
        return store.pendingShortages(context.businessId(), branchId);
    }

    public void reviewShortage(AccessContext context, UUID shortageId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var branchId = store.shortageBranch(businessId, shortageId).orElseThrow(DomainException::notFound);
            if (!context.allows(Permission.STOCK_ADJUST, branchId, context.personId())) {
                throw DomainException.forbidden();
            }
            if (!store.reviewShortage(businessId, shortageId, context.personId())) {
                throw new DomainException(Kind.CONFLICT, "SHORTAGE_ALREADY_REVIEWED", "Este producto ya fue revisado.");
            }
            return null;
        });
    }

    public SaleSettings settings(AccessContext context) {
        return store.settings(context.businessId());
    }

    public void changeSettings(AccessContext context, SaleSettings settings) {
        store.changeSettings(context.businessId(), settings);
    }

    public List<WalletPending> walletsPending(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.CASH_VIEW, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        return store.walletsPending(context.businessId(), branchId);
    }

    /** Only someone who can see the money decides whether a wallet payment really arrived. */
    public SaleDetail reviewWallet(AccessContext context, UUID saleId, boolean received, String note) {
        var businessId = context.businessId();
        var cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (!received && cleanNote == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "NOTE_REQUIRED", "Explica qué pasó con este pago.");
        }
        return store.inTransaction(businessId, () -> {
            var sale = store.find(businessId, saleId).orElseThrow(DomainException::notFound);
            if (!context.allows(Permission.CASH_VIEW, sale.branchId(), context.personId())) {
                throw DomainException.forbidden();
            }
            if (!store.reviewWallet(businessId, saleId, received, cleanNote, context.personId())) {
                throw new DomainException(Kind.CONFLICT, "WALLET_NOT_PENDING", "Este pago no está pendiente de confirmar.");
            }
            return sale;
        });
    }

    /** What was sold as a miscellaneous item and still waits for a decision, newest first. */
    public List<UnregisteredItem> unregisteredItems(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.PRODUCT_MANAGE, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        return store.unregisteredItems(context.businessId(), branchId);
    }

    /**
     * Links the item to the product created for it, or records that it will not be registered. The sale itself never
     * changes and no stock is withdrawn afterwards.
     */
    public void resolveUnregistered(AccessContext context, UUID lineId, UUID productId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var branchId = store.unregisteredBranch(businessId, lineId).orElseThrow(DomainException::notFound);
            if (!context.allows(Permission.PRODUCT_MANAGE, branchId, context.personId())) {
                throw DomainException.forbidden();
            }
            if (productId != null && !store.productExists(businessId, productId)) {
                throw DomainException.notFound();
            }
            if (!store.resolveUnregistered(businessId, lineId, productId, context.personId())) {
                throw new DomainException(Kind.CONFLICT, "ITEM_ALREADY_RESOLVED", "Este producto ya fue revisado.");
            }
            return null;
        });
    }

    /**
     * Lending needs the function turned on and permission to authorize credit. What goes past the customer's limit, or all of
     * it when there is no limit, must fit in the seller's role. No interest is ever added.
     */
    private long lend(Checkout checkout, CreditRequest request, long total) {
        var businessId = checkout.businessId();
        var context = checkout.context();
        if (!store.usesCustomerCredit(businessId)) {
            throw new DomainException(Kind.FORBIDDEN, "CREDIT_NOT_ENABLED", "Este negocio no tiene activado el fiado.");
        }
        if (!context.allows(Permission.CREDIT_AUTHORIZE, checkout.branchId(), context.personId())) {
            throw new DomainException(Kind.FORBIDDEN, "CREDIT_FORBIDDEN", "Tu rol no puede fiar.");
        }
        if (request.customerId() == null || request.amountCents() <= 0 || request.amountCents() > total) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_CREDIT", "Lo fiado debe ser mayor que cero y no pasar el total.");
        }
        var account = credit.lockAccount(businessId, request.customerId()).orElseThrow(DomainException::notFound);
        customers.requireForCredit(businessId, request.customerId());
        var limit = account.limitCents() == null ? 0 : account.limitCents();
        var after = account.balanceCents() + request.amountCents();
        var beyond = Math.min(request.amountCents(), Math.max(0, after - limit));
        if (beyond > 0 && !context.withinLimit(LimitKey.CREDIT_CENTS, beyond)) {
            throw new DomainException(
                    Kind.FORBIDDEN, "CREDIT_LIMIT_EXCEEDED", "Fiar esto pasa el límite de %s. Necesita autorización de alguien con un límite mayor.".formatted(account.displayName()));
        }
        return request.amountCents();
    }

    /** Products are always locked in the same order, so two sales can never block each other forever. */
    List<NewLine> prepareLines(Checkout checkout, List<LineRequest> requests) {
        if (requests.stream().anyMatch(request -> request.misc() != null)) {
            requireMiscItems(checkout);
        }
        var prepared = new NewLine[requests.size()];
        IntStream.range(0, requests.size()).boxed()
                .sorted(Comparator.comparing(index -> requests.get(index).productId(), Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(index -> prepared[index] = prepareLine(checkout, requests.get(index)));
        return Arrays.asList(prepared);
    }

    /** The function must be turned on for the business, and the role of the person selling must allow it. */
    private void requireMiscItems(Checkout checkout) {
        if (!store.usesMiscItems(checkout.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "MISC_ITEMS_NOT_ENABLED", "Este negocio no tiene activada la venta de productos varios.");
        }
        var context = checkout.context();
        if (!context.allows(Permission.SALES_MISC_ITEM, checkout.branchId(), context.personId())) {
            throw new DomainException(Kind.FORBIDDEN, "MISC_ITEM_FORBIDDEN", "Tu rol no puede vender productos varios.");
        }
    }

    private NewLine prepareLine(Checkout checkout, LineRequest request) {
        var layaway = checkout.purpose() == SaleStock.Purpose.LAYAWAY;
        if (layaway && request.misc() != null) {
            throw new DomainException(Kind.UNPROCESSABLE, "LAYAWAY_ONLY_PRODUCTS", "Solo se separan productos registrados.");
        }
        if (request.misc() != null) {
            var line = prepareMiscLine(request);
            if (store.namesPrescriptionProduct(checkout.businessId(), line.productName())) {
                throw new DomainException(
                        Kind.UNPROCESSABLE, "MISC_NEEDS_PRESCRIPTION", "%s se vende con receta. Búscalo en tus productos.".formatted(line.productName()));
            }
            return line;
        }
        if (request.productId() == null || request.presentationId() == null || request.seenPriceCents() == null) {
            throw invalidLine();
        }
        var product = stock.lockForSale(checkout.businessId(), request.productId()).orElseThrow(DomainException::notFound);
        requireSellable(product, request);
        if (layaway && (product.service() || product.requiresPrescription())) {
            throw new DomainException(Kind.UNPROCESSABLE, "LAYAWAY_NOT_ALLOWED", "%s no se puede separar.".formatted(product.name()));
        }
        if (request.attendedBy() != null && !store.activeStaff(checkout.businessId(), request.attendedBy())) {
            throw new DomainException(Kind.UNPROCESSABLE, "ATTENDANT_NOT_FOUND", "Elige a una persona del equipo.");
        }
        var variant = variantOf(product, request.variantId());
        var presentation = product.presentations().stream()
                .filter(item -> item.id().equals(request.presentationId()))
                .findFirst()
                .orElseThrow(DomainException::notFound);
        var priced = listPriceFor(checkout, product, presentation, variant.id(), request.quantity(), request.seenPriceCents());
        var listPrice = priced.priceCents();
        var unitPrice = priceToCharge(checkout.context(), checkout.branchId(), listPrice, request.unitPriceCents());
        var baseQuantity = SaleRules.baseQuantity(request.quantity(), presentation.factor(), product.wholeUnitsOnly());
        var withdrawn = product.service() ? new Withdrawn(0, 0) : stock.withdraw(checkout.businessId(), new Withdrawal(
                checkout.saleId(), product.id(), variant.id(), checkout.branchId(), baseQuantity, request.serials(), checkout.allowShortage(),
                checkout.today(), checkout.context().personId(), checkout.purpose()));
        return new NewLine(
                UUID.randomUUID(), product.id(), variant.id(), product.name(), variant.name(), presentation.name(), presentation.factor(), request.quantity(),
                baseQuantity, listPrice, unitPrice, SaleRules.lineTotal(unitPrice, request.quantity()), withdrawn.costCents(), withdrawn.shortage(),
                request.prescriptionVerified(), request.serials() == null ? List.of() : request.serials().stream().map(String::strip).distinct().toList(),
                request.attendedBy(), priced.source() == PriceSource.NORMAL ? listPrice : Math.max(presentation.priceCents(), listPrice), priced.source());
    }

    /**
     * The price the line starts from. At the counter it must be today's price. A sale made without internet keeps the price
     * the cashier saw, if the product really had it in the days before; the sale is then marked so the owner can see it.
     */
    private PricedLine listPriceFor(Checkout checkout, Sellable product, SaleStock.Presentation presentation, UUID variantId, long quantity, long seenPrice) {
        var pricing = checkout.pricing();
        var normal = presentation.priceCents();
        var best = pricing.enabled()
                ? WholesaleRules.bestPrice(normal, presentation.id(), wholesale.tiers(checkout.businessId(), presentation.id()), quantity, pricing.type())
                : new PricedLine(normal, PriceSource.NORMAL, null);
        var quoted = checkout.quotedPrice(presentation.id(), variantId);
        if (quoted != null && QuoteRules.priceOnConversion(quoted, best.priceCents(), false) < best.priceCents()) {
            best = new PricedLine(quoted, PriceSource.QUOTE, "Proforma");
        }
        if (seenPrice == best.priceCents()) {
            return best;
        }
        var offline = checkout.offline();
        if (offline == null) {
            throw new DomainException(Kind.CONFLICT, "PRICE_CHANGED", "El precio de %s cambió. Revisa la venta antes de cobrar.".formatted(product.name()));
        }
        // The price must have changed away from what the device saw no earlier than a week before the sale, and never
        // longer ago than a week before today, whatever date the device sends.
        var since = offline.soldAt().minus(PRICE_MEMORY);
        var floor = clock.instant().minus(PRICE_MEMORY.plus(OFFLINE_MAX_AGE));
        var from = since.isBefore(floor) ? floor : since;
        // A device that did not know the wholesale prices yet charged the normal one.
        PriceSource source = seenPrice == normal || stock.hadPriceSince(checkout.businessId(), product.id(), presentation.name(), seenPrice, from)
                ? PriceSource.NORMAL
                : pricing.enabled() ? wholesale.offeredSince(checkout.businessId(), presentation.id(), pricing.type(), normal, seenPrice, from).orElse(null) : null;
        if (source == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "PRICE_UNKNOWN", "%s no tuvo ese precio en los últimos días.".formatted(product.name()));
        }
        checkout.priceChanged().set(true);
        return new PricedLine(seenPrice, source, null);
    }

    /** The quote a sale comes from, held until the sale is saved. A voided or converted quote cannot be sold again. */
    private QuoteDetail openQuote(UUID businessId, UUID quoteId) {
        var quote = quotes.lock(businessId, quoteId, LocalDate.now(clock.withZone(BUSINESS_ZONE))).orElseThrow(DomainException::notFound);
        if (quote.status() != QuoteStatus.OPEN && quote.status() != QuoteStatus.EXPIRED) {
            throw QuoteUseCases.notOpen();
        }
        return quote;
    }

    /** A valid quote keeps its prices; an expired one sells at today's. */
    private static Map<List<UUID>, Long> quotedPrices(QuoteDetail quote) {
        if (quote == null || quote.status() != QuoteStatus.OPEN) {
            return Map.of();
        }
        var prices = new HashMap<List<UUID>, Long>();
        quote.lines().forEach(line -> prices.merge(List.of(line.presentationId(), line.variantId()), line.unitPriceCents(), Math::min));
        return prices;
    }

    /** Nothing is withdrawn: the product does not exist yet, so its stock and cost are unknown. */
    private static NewLine prepareMiscLine(LineRequest request) {
        var misc = request.misc();
        var name = misc.name() == null ? "" : misc.name().strip().replaceAll("\\s+", " ");
        var hasProductDetails = request.productId() != null || request.variantId() != null || request.presentationId() != null
                || (request.serials() != null && !request.serials().isEmpty()) || request.prescriptionVerified() || request.attendedBy() != null;
        if (hasProductDetails || name.isEmpty() || name.length() > MISC_NAME_MAX) {
            throw invalidLine();
        }
        if (misc.priceCents() <= 0) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PRICE", "Escribe el precio de %s.".formatted(name));
        }
        if (request.unitPriceCents() != null && request.unitPriceCents() != misc.priceCents()) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PRICE", "El precio de un producto varios se escribe directamente.");
        }
        var quantity = SaleRules.baseQuantity(request.quantity(), ONE, true);
        return new NewLine(
                UUID.randomUUID(), null, null, name, MISC_VARIANT, MISC_PRESENTATION, ONE, quantity, quantity, misc.priceCents(), misc.priceCents(),
                SaleRules.lineTotal(misc.priceCents(), quantity), 0, 0, false, List.of(), null);
    }

    private static DomainException invalidLine() {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_LINE", "Revisa los productos de la venta.");
    }

    private static void requireSellable(Sellable product, LineRequest request) {
        if (!product.active()) {
            throw new DomainException(Kind.CONFLICT, "PRODUCT_ARCHIVED", "%s ya no está a la venta.".formatted(product.name()));
        }
        if (product.controlled()) {
            throw new DomainException(
                    Kind.UNPROCESSABLE, "CONTROLLED_SALE_BLOCKED", "%s es un medicamento controlado. Su venta aún no está habilitada.".formatted(product.name()));
        }
        if (product.requiresPrescription() && !request.prescriptionVerified()) {
            throw new DomainException(Kind.UNPROCESSABLE, "PRESCRIPTION_REQUIRED", "Confirma que revisaste la receta de %s.".formatted(product.name()));
        }
    }

    static Variant variantOf(Sellable product, UUID requested) {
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

    private static NewPayment paymentFor(SalePayment payment, long total) {
        if (total == 0) {
            return new NewPayment(payment.method(), 0, payment.method() == PaymentMethod.CASH ? Long.valueOf(0) : null, 0, true);
        }
        if (payment.method() != PaymentMethod.CASH) {
            var wallet = payment.method() == PaymentMethod.YAPE || payment.method() == PaymentMethod.PLIN;
            return new NewPayment(payment.method(), total, null, 0, !wallet || payment.walletConfirmed());
        }
        var tendered = payment.tenderedCents() == null ? total : payment.tenderedCents();
        if (tendered < total) {
            throw new DomainException(Kind.UNPROCESSABLE, "INSUFFICIENT_CASH", "El monto recibido no alcanza.");
        }
        return new NewPayment(PaymentMethod.CASH, total, tendered, tendered - total, true);
    }
}
