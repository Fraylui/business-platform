package com.businessplatform.alert.application;

import com.businessplatform.alert.application.port.AlertStore;
import com.businessplatform.alert.application.port.AlertStore.Found;
import com.businessplatform.alert.domain.AlertModels.AlertKind;
import com.businessplatform.alert.domain.AlertModels.AlertList;
import com.businessplatform.alert.domain.AlertModels.AlertSettings;
import com.businessplatform.alert.domain.AlertModels.AlertView;
import com.businessplatform.alert.domain.AlertTexts;
import com.businessplatform.common.DomainException;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Alerts are calculated at the moment from the records that already exist. Each person sees only what their role covers
 * at the branch, minus what they silenced, and only what the business turned on.
 */
@Service
public class AlertUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private final AlertStore store;
    private final Clock clock;

    public AlertUseCases(AlertStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public AlertList current(AccessContext context, UUID branchId) {
        var businessId = context.businessId();
        if (!store.branchExists(businessId, branchId)) {
            throw DomainException.notFound();
        }
        var muted = store.muted(businessId, context.personId());
        var alerts = alertsFor(context, branchId).stream().filter(alert -> !muted.contains(alert.kind())).toList();
        return new AlertList(alerts, muted.stream().sorted().toList());
    }

    /** Every alert the person's role covers at the branch, before their silences. */
    public List<AlertView> alertsFor(AccessContext context, UUID branchId) {
        var businessId = context.businessId();
        var settings = store.settings(businessId);
        var today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        var alerts = new ArrayList<AlertView>();
        var stock = can(context, branchId, Permission.PRODUCT_MANAGE) || can(context, branchId, Permission.STOCK_ADJUST)
                || can(context, branchId, Permission.PURCHASE_REGISTER);
        if (settings.lowStock() && stock) {
            add(alerts, AlertKind.LOW_STOCK, store.lowStock(businessId, branchId), "producto con poco stock", "productos con poco stock", "/productos");
        }
        if (settings.expiring() && stock) {
            add(alerts, AlertKind.EXPIRING, store.expiring(businessId, branchId, today.plusDays(settings.expiryAlertDays())), "producto vence pronto",
                    "productos vencen pronto", "/productos");
        }
        if (settings.overdueCreditDays() > 0 && context.has(Permission.CREDIT_AUTHORIZE)) {
            var quietSince = today.minusDays(settings.overdueCreditDays()).atStartOfDay(BUSINESS_ZONE).toInstant();
            add(alerts, AlertKind.OVERDUE_CREDIT, store.overdueCredit(businessId, quietSince),
                    "cliente no paga hace más de %d días".formatted(settings.overdueCreditDays()),
                    "clientes no pagan hace más de %d días".formatted(settings.overdueCreditDays()), "/clientes");
        }
        if (settings.walletPending() && can(context, branchId, Permission.CASH_VIEW)) {
            add(alerts, AlertKind.WALLET_PENDING, store.walletPending(businessId, branchId), "pago por Yape o Plin sin confirmar",
                    "pagos por Yape o Plin sin confirmar", "/caja");
        }
        if (settings.supplierDueDays() > 0 && can(context, branchId, Permission.PURCHASE_VIEW)) {
            add(alerts, AlertKind.SUPPLIER_DUE, store.supplierDue(businessId, branchId, today.plusDays(settings.supplierDueDays())),
                    "deuda con proveedores vence pronto", "deudas con proveedores vencen pronto", "/compras");
        }
        var sells = can(context, branchId, Permission.SALES_SELL);
        if (settings.layawayOverdue() && sells) {
            add(alerts, AlertKind.LAYAWAY_OVERDUE, store.layawayOverdue(businessId, branchId, today), "separado pasó su fecha",
                    "separados pasaron su fecha", "/separados");
        }
        if (settings.workOrderLate() && sells && store.usesWorkOrders(businessId)) {
            add(alerts, AlertKind.WORK_ORDER_LATE, store.workOrderLate(businessId, branchId, today), "orden de trabajo atrasada",
                    "órdenes de trabajo atrasadas", "/ordenes");
        }
        if (settings.nrusCategory() != null && seesWholeBusiness(context)) {
            var cap = store.taxCap(businessId, settings.nrusCategory());
            var first = today.withDayOfMonth(1);
            var last = today.withDayOfMonth(today.lengthOfMonth());
            var moved = store.monthMovement(
                    businessId, first.atStartOfDay(BUSINESS_ZONE).toInstant(), last.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant(), first, last);
            if (moved * 100 >= cap.monthlyCapCents() * cap.warnPercent()) {
                alerts.add(new AlertView(
                        AlertKind.NRUS_LIMIT, 1, "Llevas %s de %s este mes".formatted(AlertTexts.money(moved), AlertTexts.money(cap.monthlyCapCents())),
                        "Según lo registrado en el sistema. Revísalo con tu contador por el Nuevo RUS.", "/reportes"));
            }
        }
        return alerts;
    }

    public AlertSettings settings(AccessContext context) {
        return store.settings(context.businessId());
    }

    public void changeSettings(AccessContext context, AlertSettings settings) {
        if (!context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        store.saveSettings(context.businessId(), settings);
    }

    public void mute(AccessContext context, AlertKind kind, boolean muted) {
        store.mute(context.businessId(), context.personId(), kind, muted);
    }

    private static void add(List<AlertView> alerts, AlertKind kind, Found found, String one, String many, String link) {
        if (found.count() > 0) {
            alerts.add(new AlertView(kind, found.count(), AlertTexts.count(found.count(), one, many), AlertTexts.names(found.names(), found.count()), link));
        }
    }

    private static boolean can(AccessContext context, UUID branchId, Permission permission) {
        return context.allows(permission, branchId, context.personId());
    }

    /** The tax regime counts the whole business, so only who sees all of it gets this alert. */
    private static boolean seesWholeBusiness(AccessContext context) {
        return context.owner() || context.permissions().get(Permission.REPORT_VIEW) == AccessScope.ALL;
    }
}
