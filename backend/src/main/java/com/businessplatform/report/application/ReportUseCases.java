package com.businessplatform.report.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.report.application.port.ReportStore;
import com.businessplatform.report.domain.Csv;
import com.businessplatform.report.domain.ReportModels.ReportDayAmount;
import com.businessplatform.report.domain.ReportModels.ReportHourAmount;
import com.businessplatform.report.domain.ReportModels.ReportIdleProduct;
import com.businessplatform.report.domain.ReportModels.ReportLossReason;
import com.businessplatform.report.domain.ReportModels.ReportLosses;
import com.businessplatform.report.domain.ReportModels.ReportPersonAmount;
import com.businessplatform.report.domain.ReportModels.ReportPreviousPeriod;
import com.businessplatform.report.domain.ReportModels.ReportProductAmount;
import com.businessplatform.report.domain.ReportModels.ReportSummary;
import com.businessplatform.report.domain.ReportModels.ReportTimeline;
import com.businessplatform.report.domain.ReportModels.ReportWaiter;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Reports answer the owner's questions from the records that already exist, with the same rules as the sales screen.
 * Whoever may only see their own sales gets reports of their own sales; profit and stock value need permission to see
 * costs.
 */
@Service
public class ReportUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final long LONGEST_RANGE_DAYS = 366;
    private static final UUID SOMEONE_ELSE = new UUID(0, 0);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final ReportStore store;
    private final Clock clock;

    public ReportUseCases(ReportStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Who a report covers: everyone at the branch, or only the person asking. */
    private record Reach(UUID soldBy, boolean withCosts) {

        boolean onlyMine() {
            return soldBy != null;
        }
    }

    public ReportSummary summary(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        var reach = reach(context, branchId, from, to);
        var businessId = context.businessId();
        var totals = store.totals(businessId, branchId, start(from), start(to.plusDays(1)), reach.soldBy());
        var days = ChronoUnit.DAYS.between(from, to) + 1;
        var previousTo = from.minusDays(1);
        var previousFrom = previousTo.minusDays(days - 1);
        var previous = store.totals(businessId, branchId, start(previousFrom), start(from), reach.soldBy());
        return new ReportSummary(
                from,
                to,
                totals.count(),
                totals.totalCents(),
                totals.count() == 0 ? 0 : Math.round((double) totals.totalCents() / totals.count()),
                totals.returnsCents(),
                totals.totalCents() - totals.returnsCents(),
                reach.withCosts() ? Long.valueOf(totals.grossProfitCents()) : null,
                store.byMethod(businessId, branchId, start(from), start(to.plusDays(1)), reach.soldBy()),
                new ReportPreviousPeriod(
                        previousFrom, previousTo, previous.count(), previous.totalCents(), reach.withCosts() ? Long.valueOf(previous.grossProfitCents()) : null),
                reach.onlyMine(),
                totals.wholesaleCents(),
                totals.wholesaleGivenUpCents());
    }

    public ReportTimeline timeline(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        var reach = reach(context, branchId, from, to);
        var sales = store.sales(context.businessId(), branchId, start(from), start(to.plusDays(1)), reach.soldBy());
        var days = Stream.iterate(from, day -> !day.isAfter(to), day -> day.plusDays(1))
                .map(day -> {
                    var those = sales.stream().filter(sale -> LocalDate.ofInstant(sale.soldAt(), BUSINESS_ZONE).equals(day)).toList();
                    return new ReportDayAmount(day, those.size(), those.stream().mapToLong(ReportStore.Sold::totalCents).sum());
                })
                .toList();
        var hours = IntStream.range(0, 24)
                .mapToObj(hour -> {
                    var those = sales.stream().filter(sale -> sale.soldAt().atZone(BUSINESS_ZONE).getHour() == hour).toList();
                    return new ReportHourAmount(hour, those.size(), those.stream().mapToLong(ReportStore.Sold::totalCents).sum());
                })
                .toList();
        return new ReportTimeline(days, hours);
    }

    public List<ReportProductAmount> topProducts(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        var reach = reach(context, branchId, from, to);
        return store.topProducts(context.businessId(), branchId, start(from), start(to.plusDays(1)), reach.soldBy(), 50).stream()
                .map(item -> reach.withCosts() ? item : new ReportProductAmount(item.productId(), item.name(), item.unit(), item.quantity(), item.amountCents(), null))
                .toList();
    }

    public List<ReportPersonAmount> people(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        var reach = reach(context, branchId, from, to);
        return store.people(context.businessId(), branchId, start(from), start(to.plusDays(1)), reach.soldBy());
    }

    /** Sales by waiter. Whoever sees only their own sales sees only what they served. */
    public List<ReportWaiter> waiters(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        var reach = reach(context, branchId, from, to);
        return store.waiters(context.businessId(), branchId, start(from), start(to.plusDays(1)), reach.soldBy());
    }

    /**
     * What left without a sale, at cost. Only whoever sees the whole branch and its costs may know it: it names people and
     * reveals what the merchandise cost.
     */
    public ReportLosses losses(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        var reach = reach(context, branchId, from, to);
        if (reach.onlyMine() || !reach.withCosts()) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        var days = ChronoUnit.DAYS.between(from, to) + 1;
        var reasons = store.lossReasons(businessId, branchId, start(from), start(to.plusDays(1)));
        var previous = store.lossReasons(businessId, branchId, start(from.minusDays(days)), start(from));
        return new ReportLosses(
                from,
                to,
                reasons.stream().mapToLong(ReportLossReason::valueCents).sum(),
                previous.stream().mapToLong(ReportLossReason::valueCents).sum(),
                reasons,
                store.lossProducts(businessId, branchId, start(from), start(to.plusDays(1)), 20),
                store.lossPeople(businessId, branchId, start(from), start(to.plusDays(1))));
    }

    /** Only whoever sees the whole branch learns what does not sell. */
    public List<ReportIdleProduct> idleProducts(AccessContext context, UUID branchId, int days) {
        var reach = reach(context, branchId, today(), today());
        if (reach.onlyMine()) {
            throw DomainException.forbidden();
        }
        if (days < 1 || days > 365) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PERIOD", "Elige entre 1 y 365 días.");
        }
        return store.idleProducts(context.businessId(), branchId, start(today().minusDays(days - 1L))).stream()
                .map(item -> reach.withCosts() ? item : new ReportIdleProduct(item.productId(), item.name(), item.unit(), item.stock(), null, item.lastSoldAt()))
                .toList();
    }

    public record Download(String fileName, byte[] content) {}

    public Download salesFile(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        requireExport(context, branchId);
        var reach = reach(context, branchId, from, to);
        var rows = store.saleRows(context.businessId(), branchId, start(from), start(to.plusDays(1)), reach.soldBy()).stream()
                .map(row -> {
                    var at = row.soldAt().atZone(BUSINESS_ZONE);
                    return List.of(DAY.format(at), TIME.format(at), row.code(), row.sellerName() == null ? "" : row.sellerName(), methodName(row.method()),
                            Csv.money(row.totalCents()));
                })
                .toList();
        return new Download(
                "ventas-%s-%s.csv".formatted(from, to), Csv.of(List.of("Fecha", "Hora", "Código", "Vendedor", "Medio de pago", "Total (S/)"), rows));
    }

    public Download topProductsFile(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        requireExport(context, branchId);
        var items = topProducts(context, branchId, from, to);
        var withProfit = items.stream().anyMatch(item -> item.profitCents() != null);
        var header = withProfit ? List.of("Producto", "Cantidad", "Monto (S/)", "Ganancia (S/)") : List.of("Producto", "Cantidad", "Monto (S/)");
        var rows = items.stream()
                .map(item -> withProfit
                        ? List.of(item.name(), Csv.quantity(item.quantity()), Csv.money(item.amountCents()), Csv.money(item.profitCents()))
                        : List.of(item.name(), Csv.quantity(item.quantity()), Csv.money(item.amountCents())))
                .toList();
        return new Download("productos-%s-%s.csv".formatted(from, to), Csv.of(header, rows));
    }

    private Reach reach(AccessContext context, UUID branchId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > LONGEST_RANGE_DAYS) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PERIOD", "Elige un período de hasta un año.");
        }
        if (!store.branchExists(context.businessId(), branchId)) {
            throw DomainException.notFound();
        }
        var withCosts = context.allows(Permission.COST_VIEW, branchId, SOMEONE_ELSE);
        if (context.allows(Permission.REPORT_VIEW, branchId, SOMEONE_ELSE)) {
            return new Reach(null, withCosts);
        }
        if (context.allows(Permission.REPORT_VIEW, branchId, context.personId())) {
            return new Reach(context.personId(), withCosts);
        }
        throw DomainException.forbidden();
    }

    private static void requireExport(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.DATA_EXPORT, branchId, SOMEONE_ELSE)) {
            throw DomainException.forbidden();
        }
    }

    private static String methodName(String method) {
        return switch (method) {
            case "CASH" -> "Efectivo";
            case "YAPE" -> "Yape";
            case "PLIN" -> "Plin";
            case "TRANSFER" -> "Transferencia";
            case "CARD" -> "Tarjeta";
            default -> method;
        };
    }

    private static Instant start(LocalDate day) {
        return day.atStartOfDay(BUSINESS_ZONE).toInstant();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }
}
