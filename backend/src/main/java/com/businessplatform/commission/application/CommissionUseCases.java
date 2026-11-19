package com.businessplatform.commission.application;

import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.SaleCash.CommissionPayment;
import com.businessplatform.commission.SaleCommissions;
import com.businessplatform.commission.application.port.CommissionStore;
import com.businessplatform.commission.application.port.CommissionStore.NewEntry;
import com.businessplatform.commission.domain.CommissionModels.CommissionBase;
import com.businessplatform.commission.domain.CommissionModels.CommissionSettings;
import com.businessplatform.commission.domain.CommissionModels.CommissionSummary;
import com.businessplatform.commission.domain.CommissionModels.PayMethod;
import com.businessplatform.commission.domain.CommissionModels.CommissionPayRequest;
import com.businessplatform.commission.domain.CommissionModels.CommissionPersonDetail;
import com.businessplatform.commission.domain.CommissionModels.CommissionPersonTotal;
import com.businessplatform.commission.domain.CommissionModels.ProductGoesTo;
import com.businessplatform.commission.domain.CommissionModels.CommissionRuleChange;
import com.businessplatform.commission.domain.CommissionModels.RuleKind;
import com.businessplatform.commission.domain.CommissionModels.CommissionRuleView;
import com.businessplatform.commission.domain.CommissionRules;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.Permission;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Commissions are calculated when something is sold, with the rule in force at that moment, and kept. Changing a rule
 * later never changes the past. Each person always sees their own; seeing everyone's and paying need permission.
 */
@Service
public class CommissionUseCases implements SaleCommissions {

    private static final long LONGEST_RANGE_DAYS = 366;
    private static final long MOST_PER_UNIT_CENTS = 100_000_000L;

    private final CommissionStore store;
    private final SaleCash cash;

    public CommissionUseCases(CommissionStore store, SaleCash cash) {
        this.store = store;
        this.cash = cash;
    }

    @Override
    public void recordSale(UUID businessId, UUID branchId, UUID sellerId, List<SoldLine> lines) {
        if (!store.enabled(businessId)) {
            return;
        }
        var settings = store.settings(businessId);
        for (var line : lines) {
            if (line.productId() == null) {
                continue;
            }
            var person = earner(businessId, settings, line, sellerId);
            var rule = store.ruleFor(businessId, line.productId(), person);
            if (rule.isEmpty()) {
                continue;
            }
            var base = settings.base() == CommissionBase.LIST ? line.listTotalCents() : line.chargedTotalCents();
            var amount = CommissionRules.amount(rule.get().kind(), rule.get().basisPoints(), rule.get().amountCents(), base, line.quantity());
            if (amount > 0) {
                store.insertEntry(businessId, new NewEntry(
                        line.saleLineId(), null, person, branchId, base, rule.get().kind(), rule.get().basisPoints(), amount));
            }
        }
    }

    /** A service goes to whoever did it; a product to whoever the business chose, and to the seller when nobody else attended. */
    private UUID earner(UUID businessId, CommissionSettings settings, SoldLine line, UUID sellerId) {
        if (line.attendedBy() == null) {
            return sellerId;
        }
        if (store.isService(businessId, line.productId()) || settings.productGoesTo() == ProductGoesTo.ATTENDANT) {
            return line.attendedBy();
        }
        return sellerId;
    }

    @Override
    public void recordReturn(UUID businessId, UUID returnId, List<ReturnedLine> lines) {
        for (var line : lines) {
            store.earnedBy(businessId, line.saleLineId()).ifPresent(earned -> {
                var left = earned.amountCents() - earned.takenBackCents();
                var back = Math.min(left, CommissionRules.share(earned.amountCents(), line.returnedQuantity(), line.soldQuantity()));
                if (back > 0) {
                    store.insertEntry(businessId, new NewEntry(
                            line.saleLineId(), returnId, earned.personId(), earned.branchId(),
                            CommissionRules.share(earned.baseCents(), line.returnedQuantity(), line.soldQuantity()), earned.kind(), earned.basisPoints(), -back));
                }
            });
        }
    }

    public CommissionSettings settings(AccessContext context) {
        requireEnabled(context);
        requireManager(context);
        return store.settings(context.businessId());
    }

    public void changeSettings(AccessContext context, CommissionSettings settings) {
        requireEnabled(context);
        requireManager(context);
        store.saveSettings(context.businessId(), settings);
    }

    public List<CommissionRuleView> rules(AccessContext context, UUID productId) {
        requireEnabled(context);
        if (!context.has(Permission.COMMISSION_MANAGE) && !context.has(Permission.COMMISSION_VIEW)) {
            throw DomainException.forbidden();
        }
        if (!store.productExists(context.businessId(), productId)) {
            throw DomainException.notFound();
        }
        return store.rules(context.businessId(), productId);
    }

    /** A new rule never edits the old one: it is recorded on top and applies from now on. */
    public void changeRule(AccessContext context, UUID productId, CommissionRuleChange change) {
        requireEnabled(context);
        requireManager(context);
        var businessId = context.businessId();
        if (!store.productExists(businessId, productId)) {
            throw DomainException.notFound();
        }
        if (change.personId() != null && !store.activeStaff(businessId, change.personId())) {
            throw new DomainException(Kind.UNPROCESSABLE, "PERSON_NOT_FOUND", "Elige a una persona del equipo.");
        }
        switch (change.kind()) {
            case PERCENT -> {
                int points;
                try {
                    points = CommissionRules.basisPoints(change.percent());
                } catch (IllegalArgumentException invalid) {
                    throw invalidRule("El porcentaje debe ser mayor que 0 y hasta 100, con dos decimales como máximo.");
                }
                store.insertRule(businessId, productId, change.personId(), RuleKind.PERCENT, points, null, context.personId());
            }
            case FIXED -> {
                if (change.amountCents() == null || change.amountCents() <= 0 || change.amountCents() > MOST_PER_UNIT_CENTS) {
                    throw invalidRule("Escribe el monto de la comisión por unidad.");
                }
                store.insertRule(businessId, productId, change.personId(), RuleKind.FIXED, null, change.amountCents(), context.personId());
            }
            case NONE -> store.insertRule(businessId, productId, change.personId(), RuleKind.NONE, null, null, context.personId());
        }
    }

    public CommissionSummary summary(AccessContext context, LocalDate from, LocalDate to) {
        requireEnabled(context);
        requireRange(from, to);
        var businessId = context.businessId();
        var reach = reach(context);
        var people = reach.everyone()
                ? store.totals(businessId, from, to, reach.branches(), null)
                : store.totals(businessId, from, to, null, context.personId());
        return new CommissionSummary(from, to, people, context.has(Permission.COMMISSION_MANAGE), store.settings(businessId).recordPayments());
    }

    /** Someone else's detail "does not exist" for whoever may not see it. */
    public CommissionPersonDetail detail(AccessContext context, UUID personId, LocalDate from, LocalDate to) {
        requireEnabled(context);
        requireRange(from, to);
        var businessId = context.businessId();
        var reach = reach(context);
        var self = personId.equals(context.personId());
        if (!self && !reach.everyone()) {
            throw DomainException.notFound();
        }
        var branches = self ? null : reach.branches();
        var name = store.staffName(businessId, personId).orElseThrow(DomainException::notFound);
        var total = store.totals(businessId, from, to, branches, personId).stream().findFirst()
                .orElse(new CommissionPersonTotal(personId, name, 0, 0, branches == null ? store.owed(businessId, personId) : 0, 0));
        return new CommissionPersonDetail(
                personId, name, total.earnedCents(), total.paidCents(), total.owedCents(), store.entries(businessId, personId, from, to, branches),
                store.payments(businessId, personId, from, to, branches));
    }

    public record CommissionPaymentResult(UUID id, long owedCents) {}

    /** Never more than is owed. Cash leaves the register under its usual rules. */
    public CommissionPaymentResult pay(AccessContext context, CommissionPayRequest request) {
        requireEnabled(context);
        var businessId = context.businessId();
        if (!context.allows(Permission.COMMISSION_MANAGE, request.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        return store.inTransaction(businessId, () -> {
            if (!store.settings(businessId).recordPayments()) {
                throw new DomainException(Kind.CONFLICT, "PAYMENTS_NOT_RECORDED", "Este negocio no registra los pagos de comisiones.");
            }
            if (!store.branchExists(businessId, request.branchId())) {
                throw DomainException.notFound();
            }
            store.staffName(businessId, request.personId()).orElseThrow(DomainException::notFound);
            var owed = store.lockOwed(businessId, request.personId());
            if (request.amountCents() <= 0 || request.amountCents() > owed) {
                throw new DomainException(Kind.UNPROCESSABLE, "PAYMENT_EXCEEDS_BALANCE", "El pago no puede pasar lo que se le debe.");
            }
            var paymentId = UUID.randomUUID();
            var note = request.note() == null || request.note().isBlank() ? null : request.note().strip();
            store.insertPayment(businessId, paymentId, request.personId(), request.branchId(), request.method(), request.amountCents(), note, context.personId());
            if (request.method() == PayMethod.CASH) {
                cash.recordCommissionPayment(businessId, new CommissionPayment(paymentId, request.branchId(), context.personId(), request.amountCents()));
            }
            return new CommissionPaymentResult(paymentId, owed - request.amountCents());
        });
    }

    /** Who may see everyone, and in which branches; {@code null} branches means all of them. */
    private record Reach(boolean everyone, Set<UUID> branches) {}

    private static Reach reach(AccessContext context) {
        var scopes = Set.of(Permission.COMMISSION_VIEW, Permission.COMMISSION_MANAGE).stream()
                .map(permission -> context.permissions().get(permission))
                .filter(scope -> scope != null && scope != AccessScope.OWN)
                .toList();
        if (scopes.isEmpty()) {
            return new Reach(false, null);
        }
        if (scopes.contains(AccessScope.ALL) || context.allBranches()) {
            return new Reach(true, null);
        }
        return new Reach(true, Set.copyOf(context.branchIds()));
    }

    private void requireEnabled(AccessContext context) {
        if (!store.enabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "COMMISSIONS_NOT_ENABLED", "Este negocio no tiene activadas las comisiones.");
        }
    }

    private static void requireManager(AccessContext context) {
        if (!context.has(Permission.COMMISSION_MANAGE)) {
            throw DomainException.forbidden();
        }
    }

    private static void requireRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > LONGEST_RANGE_DAYS) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PERIOD", "Elige un período de hasta un año.");
        }
    }

    private static DomainException invalidRule(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_COMMISSION", message);
    }
}
