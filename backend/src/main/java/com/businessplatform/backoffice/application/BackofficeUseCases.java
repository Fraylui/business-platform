package com.businessplatform.backoffice.application;

import com.businessplatform.backoffice.application.port.BackofficeStore;
import com.businessplatform.backoffice.application.port.BackofficeStore.PanelBusinessRow;
import com.businessplatform.backoffice.application.port.BackofficeStore.NewSubscriptionPayment;
import com.businessplatform.backoffice.application.port.BackofficeStore.SubscriptionPayment;
import com.businessplatform.backoffice.application.port.BackofficeStore.PlatformSettings;
import com.businessplatform.backoffice.domain.SubscriptionStatus;
import com.businessplatform.backoffice.domain.SubscriptionStatus.Terms;
import com.businessplatform.category.PaidExtra;
import com.businessplatform.category.PaidExtras;
import com.businessplatform.team.BranchCapacity;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.TwoStepService;
import com.businessplatform.tenancy.TenancyService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * What the people who run the platform can do. Every entry checks that the caller is an operator with two-step
 * verification on; anyone else is told the panel does not exist. Every change is audited.
 */
@Service
public class BackofficeUseCases {

    static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final Set<String> METHODS = Set.of("YAPE", "PLIN", "TRANSFER", "CASH");

    private final BackofficeStore store;
    private final TwoStepService twoStep;
    private final TenancyService tenancy;
    private final PaidExtras extras;
    private final BranchCapacity branches;
    private final Clock clock;

    public BackofficeUseCases(BackofficeStore store, TwoStepService twoStep, TenancyService tenancy, PaidExtras extras, BranchCapacity branches, Clock clock) {
        this.branches = branches;
        this.store = store;
        this.twoStep = twoStep;
        this.tenancy = tenancy;
        this.extras = extras;
        this.clock = clock;
    }

    /** The operator who is acting, or a 404 for anyone else. */
    public UUID operator(AuthenticatedPerson person) {
        if (person == null || person.mustChangePassword() || !store.isOperator(person.personId()) || !twoStep.isActive(person.personId())) {
            throw DomainException.notFound();
        }
        return person.personId();
    }

    public record OperatorCheck(boolean operator) {}

    /** Tells a person only about themselves whether they may open the panel, so their account screen can link to it. */
    public OperatorCheck check(AuthenticatedPerson person) {
        return new OperatorCheck(!person.mustChangePassword() && store.isOperator(person.personId()) && twoStep.isActive(person.personId()));
    }

    public record PanelBusiness(UUID id, String tradeName, String districtCode, LocalDate createdOn, SubscriptionStatus status,
                               LocalDate coveredUntil, long priceCents, boolean customPrice, String ownerName, String ownerPhone) {}

    public record PlatformOverview(int businesses, Map<SubscriptionStatus, Integer> byStatus, long expectedMonthlyCents, long collectedThisMonthCents,
                           int newThisMonth, List<PanelBusiness> needAttention) {}

    public PlatformOverview overview(AuthenticatedPerson person) {
        operator(person);
        var today = today();
        var settings = store.settings();
        var views = store.businesses().stream().map(row -> view(row, settings, today)).toList();
        var byStatus = new EnumMap<SubscriptionStatus, Integer>(SubscriptionStatus.class);
        for (var status : SubscriptionStatus.values()) {
            byStatus.put(status, 0);
        }
        long expected = 0;
        for (var view : views) {
            byStatus.merge(view.status(), 1, Integer::sum);
            if (view.status() == SubscriptionStatus.ACTIVE || view.status() == SubscriptionStatus.DUE_SOON || view.status() == SubscriptionStatus.GRACE) {
                expected += view.priceCents();
            }
        }
        var month = YearMonth.from(today);
        var attention = views.stream()
                .filter(view -> view.status() == SubscriptionStatus.GRACE || view.status() == SubscriptionStatus.OVERDUE || view.status() == SubscriptionStatus.DUE_SOON)
                .sorted(Comparator.comparing(PanelBusiness::coveredUntil))
                .limit(20)
                .toList();
        return new PlatformOverview(views.size(), byStatus, expected, store.collectedBetween(month.atDay(1), month.plusMonths(1).atDay(1)),
                (int) views.stream().filter(view -> !view.createdOn().isBefore(month.atDay(1))).count(), attention);
    }

    public List<PanelBusiness> businesses(AuthenticatedPerson person, String query, SubscriptionStatus status) {
        operator(person);
        var today = today();
        var settings = store.settings();
        var needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        return store.businesses().stream()
                .filter(row -> needle.isEmpty() || matches(row, needle))
                .map(row -> view(row, settings, today))
                .filter(view -> status == null || view.status() == status)
                .sorted(Comparator.comparing((PanelBusiness view) -> view.tradeName().toLowerCase(Locale.ROOT)))
                .toList();
    }

    /** {@code branchesAllowed} is how many branches the business has contracted; {@code branchesUsed}, how many it has. */
    public record PanelBusinessDetail(PanelBusiness business, String holdReason, String note, List<SubscriptionPayment> payments, Set<PaidExtra> extras,
                                 List<PaidExtra> availableExtras, LocalDate trialEnd, int branchesAllowed, int branchesUsed) {}

    public PanelBusinessDetail business(AuthenticatedPerson person, UUID businessId) {
        operator(person);
        return detail(businessId);
    }

    public record SubscriptionPaymentRequest(UUID requestId, long amountCents, String method, LocalDate paidOn, int months, String reference) {}

    /** Records a payment and, when it brings a held business up to date, lets its team back in. */
    public PanelBusinessDetail recordPayment(AuthenticatedPerson person, UUID businessId, SubscriptionPaymentRequest request) {
        var operator = operator(person);
        var row = row(businessId);
        var today = today();
        if (request.amountCents() <= 0 || request.amountCents() > 100_000_000) {
            throw new DomainException(Kind.INVALID, "INVALID_AMOUNT", "Escribe el monto pagado.");
        }
        if (request.method() == null || !METHODS.contains(request.method())) {
            throw new DomainException(Kind.INVALID, "INVALID_METHOD", "Elige cómo pagó.");
        }
        if (request.months() < 1 || request.months() > 12) {
            throw new DomainException(Kind.INVALID, "INVALID_MONTHS", "El pago cubre de 1 a 12 meses.");
        }
        var paidOn = request.paidOn() == null ? today : request.paidOn();
        if (paidOn.isAfter(today) || paidOn.isBefore(today.minusDays(60))) {
            throw new DomainException(Kind.INVALID, "INVALID_PAID_ON", "La fecha del pago debe ser de los últimos 60 días.");
        }
        var reference = blankToNull(request.reference());
        if (reference != null && reference.length() > 60) {
            throw new DomainException(Kind.INVALID, "INVALID_REFERENCE", "El número de operación es muy largo.");
        }
        if (request.requestId() == null) {
            throw new DomainException(Kind.INVALID, "INVALID_REQUEST", "Vuelve a abrir el formulario del pago.");
        }
        var covers = SubscriptionStatus.nextCover(paidOn, row.paidUntil(), request.months());
        if (!store.recordPayment(businessId, new NewSubscriptionPayment(request.requestId(), request.amountCents(), request.method(), paidOn, covers, reference), operator)) {
            return detail(businessId);
        }
        store.audit(operator, "backoffice.payment_recorded", businessId);
        if (row.heldAt() != null && !covers.isBefore(today)) {
            tenancy.release(businessId);
            store.audit(operator, "backoffice.business_released", businessId);
        }
        return detail(businessId);
    }

    public record SubscriptionTermsRequest(Long priceCents, String note) {}

    public PanelBusinessDetail saveTerms(AuthenticatedPerson person, UUID businessId, SubscriptionTermsRequest request) {
        var operator = operator(person);
        row(businessId);
        if (request.priceCents() != null && (request.priceCents() < 0 || request.priceCents() > 10_000_000)) {
            throw new DomainException(Kind.INVALID, "INVALID_PRICE", "Escribe un precio válido.");
        }
        var note = blankToNull(request.note());
        if (note != null && note.length() > 400) {
            throw new DomainException(Kind.INVALID, "INVALID_NOTE", "La nota es muy larga.");
        }
        store.saveTerms(businessId, request.priceCents(), note);
        store.audit(operator, "backoffice.terms_saved", businessId);
        return detail(businessId);
    }

    public PanelBusinessDetail setExtra(AuthenticatedPerson person, UUID businessId, PaidExtra extra, boolean on) {
        var operator = operator(person);
        row(businessId);
        if (on) {
            extras.grant(businessId, extra, operator);
        } else {
            extras.revoke(businessId, extra, operator);
        }
        store.audit(operator, on ? "backoffice.extra_granted" : "backoffice.extra_revoked", businessId);
        return detail(businessId);
    }

    /** How many branches the business has contracted. Never fewer than it already has. */
    public PanelBusinessDetail setBranches(AuthenticatedPerson person, UUID businessId, int count) {
        var operator = operator(person);
        row(businessId);
        branches.setAllowed(businessId, count);
        store.audit(operator, "backoffice.branches_set", businessId);
        return detail(businessId);
    }

    public PanelBusinessDetail hold(AuthenticatedPerson person, UUID businessId, String reason) {
        var operator = operator(person);
        row(businessId);
        var why = blankToNull(reason);
        if (why == null || why.length() > 200) {
            throw new DomainException(Kind.INVALID, "INVALID_REASON", "Escribe por qué se suspende (hasta 200 letras).");
        }
        tenancy.hold(businessId, why);
        store.audit(operator, "backoffice.business_held", businessId);
        return detail(businessId);
    }

    public PanelBusinessDetail release(AuthenticatedPerson person, UUID businessId) {
        var operator = operator(person);
        row(businessId);
        tenancy.release(businessId);
        store.audit(operator, "backoffice.business_released", businessId);
        return detail(businessId);
    }

    public PlatformSettings settings(AuthenticatedPerson person) {
        operator(person);
        return store.settings();
    }

    public PlatformSettings saveSettings(AuthenticatedPerson person, PlatformSettings settings) {
        var operator = operator(person);
        var instructions = blankToNull(settings.paymentInstructions());
        if (settings.trialDays() < 0 || settings.trialDays() > 90 || settings.graceDays() < 0 || settings.graceDays() > 60
                || settings.defaultPriceCents() < 0 || settings.defaultPriceCents() > 10_000_000 || instructions == null || instructions.length() > 400) {
            throw new DomainException(Kind.INVALID, "INVALID_SETTINGS",
                    "Revisa los datos: prueba de 0 a 90 días, gracia de 0 a 60, un precio válido y cómo pagar (hasta 400 letras).");
        }
        var saved = new PlatformSettings(settings.trialDays(), settings.graceDays(), settings.defaultPriceCents(), instructions);
        store.saveSettings(saved);
        store.audit(operator, "backoffice.settings_saved", null);
        return saved;
    }

    /** What a business's own people are told about their subscription: shown to the owner, and to everyone while held. */
    public record SubscriptionNotice(SubscriptionStatus status, LocalDate coveredUntil, long daysLeft, long priceCents, String paymentInstructions) {}

    public SubscriptionNotice notice(UUID businessId) {
        var settings = store.settings();
        var today = today();
        var view = view(row(businessId), settings, today);
        return new SubscriptionNotice(view.status(), view.coveredUntil(), ChronoUnit.DAYS.between(today, view.coveredUntil()), view.priceCents(),
                settings.paymentInstructions());
    }

    private PanelBusinessDetail detail(UUID businessId) {
        var settings = store.settings();
        var row = row(businessId);
        var terms = new Terms(settings.trialDays(), settings.graceDays());
        return new PanelBusinessDetail(view(row, settings, today()), row.holdReason(), row.note(), store.payments(businessId),
                extras.granted(businessId), List.of(PaidExtra.values()), SubscriptionStatus.trialEnd(row.createdOn(), terms),
                branches.allowed(businessId), branches.used(businessId));
    }

    private PanelBusinessRow row(UUID businessId) {
        return store.business(businessId).orElseThrow(DomainException::notFound);
    }

    private static PanelBusiness view(PanelBusinessRow row, PlatformSettings settings, LocalDate today) {
        var terms = new Terms(settings.trialDays(), settings.graceDays());
        var covered = row.paidUntil() != null ? row.paidUntil() : SubscriptionStatus.trialEnd(row.createdOn(), terms);
        return new PanelBusiness(row.id(), row.tradeName(), row.districtCode(), row.createdOn(),
                SubscriptionStatus.of(today, row.createdOn(), row.paidUntil(), row.heldAt() != null, terms), covered,
                row.priceCents() != null ? row.priceCents() : settings.defaultPriceCents(), row.priceCents() != null, row.ownerName(), row.ownerPhone());
    }

    private static boolean matches(PanelBusinessRow row, String needle) {
        return row.tradeName().toLowerCase(Locale.ROOT).contains(needle)
                || (row.ownerName() != null && row.ownerName().toLowerCase(Locale.ROOT).contains(needle))
                || (row.ownerPhone() != null && row.ownerPhone().contains(needle));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(LIMA));
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
