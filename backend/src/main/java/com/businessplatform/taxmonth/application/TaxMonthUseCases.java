package com.businessplatform.taxmonth.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.IgvRates;
import com.businessplatform.taxmonth.application.port.TaxMonthStore;
import com.businessplatform.taxmonth.application.port.TaxMonthStore.CashPurchase;
import com.businessplatform.taxmonth.domain.MonthRules;
import com.businessplatform.taxmonth.domain.MonthRules.IncomeAdvance;
import com.businessplatform.taxmonth.domain.MonthRules.NrusCategory;
import com.businessplatform.taxmonth.domain.SireFile;
import com.businessplatform.taxmonth.domain.SunatComparison;
import com.businessplatform.taxmonth.domain.TaxCalendar;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * One month as SUNAT would see it, estimated from the business's own sales and purchases: for the owner, or whoever
 * configures the business, to understand and to take to the accountant. Taxes are per RUC, so it covers every branch.
 */
@Service
public class TaxMonthUseCases {

    static final ZoneId LIMA = ZoneId.of("America/Lima");

    private final TaxMonthStore store;
    private final Supplier<TaxCalendar> calendar;
    private final Clock clock;

    public TaxMonthUseCases(TaxMonthStore store, Supplier<TaxCalendar> calendar, Clock clock) {
        this.store = store;
        this.calendar = calendar;
        this.clock = clock;
    }

    public record Sales(long totalCents, long taxedValueCents, long taxCents, long exemptCents, long unaffectedCents) {}

    public record Purchases(long totalCents, long taxCents) {}

    /** The Nuevo RUS month: its category and fee, and how close it is to the monthly and yearly caps. */
    public record NuevoRus(NrusCategory category, long feeCents, long monthAmountCents, long yearAmountCents, boolean nearMonthCap,
                           boolean nearYearCap, boolean overYearCap) {}

    public record TaxMonth(YearMonth period, String regime, LocalDate dueDate, Long daysLeft, Sales sales, Purchases purchases, long igvBalanceCents,
                           IncomeAdvance income, NuevoRus nuevoRus, List<CashPurchase> cashPurchases) {}

    public TaxMonth month(AccessContext context, YearMonth requested) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        var today = LocalDate.now(clock.withZone(LIMA));
        if (requested != null && requested.isAfter(YearMonth.from(today))) {
            throw new DomainException(DomainException.Kind.UNPROCESSABLE, "FUTURE_MONTH", "Ese mes todavía no llega.");
        }
        var profile = store.profile(businessId);
        if ("NONE".equals(profile.regime())) {
            throw new DomainException(DomainException.Kind.CONFLICT, "NO_RUC",
                    "Tu negocio no tiene RUC, así que no declara a SUNAT. Si tienes RUC, elige tu régimen en Ajustes.");
        }
        var period = requested != null ? requested : nextToDeclare(today, profile.ruc());
        var from = period.atDay(1).atStartOfDay(LIMA).toInstant();
        var until = period.plusMonths(1).atDay(1).atStartOfDay(LIMA).toInstant();
        var yearFrom = period.withMonth(1).atDay(1).atStartOfDay(LIMA).toInstant();

        var sales = sales(store.sales(businessId, from, until), profile.igvPlan(), period.atDay(1), "NRUS".equals(profile.regime()));
        var bought = store.purchases(businessId, period.atDay(1), period.plusMonths(1).atDay(1));
        var purchases = new Purchases(bought.totalCents(), "NRUS".equals(profile.regime()) ? 0 : bought.taxCents());
        var yearSales = store.netSalesTotal(businessId, yearFrom, until);
        var income = MonthRules.incomeAdvance(profile.regime(), sales.totalCents() - sales.taxCents(), yearSales);

        NuevoRus nuevoRus = null;
        if ("NRUS".equals(profile.regime())) {
            var category = MonthRules.nrusCategory(sales.totalCents(), bought.totalCents());
            var yearBought = store.purchases(businessId, period.withMonth(1).atDay(1), period.plusMonths(1).atDay(1)).totalCents();
            var yearAmount = Math.max(yearSales, yearBought);
            var monthAmount = Math.max(sales.totalCents(), bought.totalCents());
            nuevoRus = new NuevoRus(category, MonthRules.nrusFee(category), monthAmount, yearAmount,
                    MonthRules.near(monthAmount, MonthRules.NRUS_CATEGORY_2_CENTS), MonthRules.near(yearAmount, MonthRules.NRUS_YEAR_CENTS),
                    yearAmount > MonthRules.NRUS_YEAR_CENTS);
        }
        var due = calendar.get().dueDate(period, profile.ruc()).orElse(null);
        return new TaxMonth(period, profile.regime(), due, due == null ? null : ChronoUnit.DAYS.between(today, due), sales, purchases,
                "NRUS".equals(profile.regime()) ? 0 : MonthRules.igvBalance(sales.taxCents(), purchases.taxCents()), income, nuevoRus,
                store.cashPurchases(businessId, period.atDay(1), period.plusMonths(1).atDay(1), MonthRules.BANKING_THRESHOLD_CENTS));
    }

    /** Last month until its return is due; once that day has passed, the month in course is the next one to declare. */
    private YearMonth nextToDeclare(LocalDate today, String ruc) {
        var previous = YearMonth.from(today).minusMonths(1);
        var due = calendar.get().dueDate(previous, ruc);
        return due.isPresent() && due.get().isBefore(today) ? YearMonth.from(today) : previous;
    }

    /** Takes the IGV out of every taxed group at its own rate; the Nuevo RUS charges no IGV at all. */
    private static Sales sales(List<TaxMonthStore.SalesGroup> groups, String igvPlan, LocalDate day, boolean nuevoRus) {
        long total = 0;
        long taxedValue = 0;
        long tax = 0;
        long exempt = 0;
        long unaffected = 0;
        for (var group : groups) {
            total += group.totalCents();
            switch (group.treatment()) {
                case "EXEMPT" -> exempt += group.totalCents();
                case "UNAFFECTED" -> unaffected += group.totalCents();
                default -> {
                    if (nuevoRus) {
                        taxedValue += group.totalCents();
                    } else {
                        var rate = group.rateBasisPoints() != null ? group.rateBasisPoints() : IgvRates.basisPoints(igvPlan, day);
                        var value = IgvRates.valueWithoutTax(group.totalCents(), rate);
                        taxedValue += value;
                        tax += group.totalCents() - value;
                    }
                }
            }
        }
        return new Sales(total, taxedValue, tax, exempt, unaffected);
    }

    public record SunatCheckRequest(String fileName, String contentBase64) {}

    public record SunatCheck(SireFile.Book book, YearMonth period, SunatComparison.SunatComparisonResult result) {}

    /**
     * Compares a SIRE proposal the owner downloaded from SUNAT with what the business recorded that month. The file is
     * read in memory and dropped: nothing of it is kept.
     */
    public SunatCheck compareWithSunat(AccessContext context, SunatCheckRequest request) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        if (!store.sunatCheckEnabled(businessId)) {
            throw new DomainException(DomainException.Kind.FORBIDDEN, "EXTRA_REQUIRED",
                    "Comparar con SUNAT es un extra. Pídelo a la plataforma para activarlo.");
        }
        var profile = store.profile(businessId);
        if (!"RER".equals(profile.regime()) && !"RMT".equals(profile.regime()) && !"GENERAL".equals(profile.regime())) {
            throw new DomainException(DomainException.Kind.CONFLICT, "NO_SIRE",
                    "Tu régimen no lleva registro de ventas ni de compras en el SIRE.");
        }
        byte[] content;
        try {
            content = request.contentBase64() == null ? new byte[0] : Base64.getDecoder().decode(request.contentBase64());
        } catch (IllegalArgumentException exception) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_SIRE_FILE", "No se pudo leer el archivo. Vuelve a elegirlo.");
        }
        var file = SireFile.read(request.fileName(), content);
        if (!file.ruc().equals(profile.ruc())) {
            throw new DomainException(DomainException.Kind.INVALID, "OTHER_RUC",
                    "El archivo es del RUC %s y tu negocio es %s.".formatted(file.ruc(), profile.ruc() == null ? "sin RUC" : profile.ruc()));
        }
        var today = LocalDate.now(clock.withZone(LIMA));
        if (file.period().isAfter(YearMonth.from(today))) {
            throw new DomainException(DomainException.Kind.INVALID, "FUTURE_MONTH", "Ese mes todavía no llega.");
        }
        var from = file.period().atDay(1);
        var until = file.period().plusMonths(1).atDay(1);
        var purchases = file.book() == SireFile.Book.RCE;
        var recorded = purchases ? store.purchaseReceipts(businessId, from, until) : store.issuedReceipts(businessId, from, until);
        return new SunatCheck(file.book(), file.period(), SunatComparison.compare(file.entries(), recorded, purchases));
    }
}
