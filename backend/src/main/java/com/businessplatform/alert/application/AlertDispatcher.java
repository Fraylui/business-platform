package com.businessplatform.alert.application;

import com.businessplatform.alert.application.port.AlertStore;
import com.businessplatform.alert.application.port.PushSender;
import com.businessplatform.alert.application.port.PushSender.Outcome;
import com.businessplatform.alert.application.port.PushStore;
import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Every few minutes, tells each person with notifications on what is new for them. Each alert reaches a person at most
 * once a day, and the message never carries amounts or names: it only invites them to open the system.
 */
@Service
public class AlertDispatcher {

    private static final Logger LOG = LoggerFactory.getLogger(AlertDispatcher.class);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final String DAILY_SUMMARY = "DAILY_SUMMARY";

    private final AlertStore alerts;
    private final AlertUseCases rules;
    private final PushStore subscriptions;
    private final PushSender sender;
    private final BusinessAccess access;
    private final Clock clock;

    public AlertDispatcher(AlertStore alerts, AlertUseCases rules, PushStore subscriptions, PushSender sender, BusinessAccess access, Clock clock) {
        this.alerts = alerts;
        this.rules = rules;
        this.subscriptions = subscriptions;
        this.sender = sender;
        this.access = access;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${platform.push.dispatch-every:PT10M}", initialDelayString = "${platform.push.dispatch-after:PT2M}")
    public void dispatch() {
        for (var personId : subscriptions.peopleWithSubscriptions()) {
            try {
                dispatchTo(personId);
            } catch (RuntimeException failure) {
                LOG.warn("Alerts for one person could not be sent", failure);
            }
        }
    }

    private void dispatchTo(UUID personId) {
        var now = clock.instant().atZone(BUSINESS_ZONE);
        var today = now.toLocalDate();
        for (var membership : alerts.businessesOf(personId)) {
            AccessContext context;
            try {
                context = access.enter(new AuthenticatedPerson(personId, null, false), membership.businessId());
            } catch (DomainException notThere) {
                continue;
            }
            var businessId = membership.businessId();
            var muted = alerts.muted(businessId, personId);
            var fresh = 0;
            for (var branchId : branchesOf(context)) {
                for (var alert : rules.alertsFor(context, branchId)) {
                    if (!muted.contains(alert.kind()) && alerts.markDelivered(businessId, personId, alert.kind() + ":" + branchId, today)) {
                        fresh++;
                    }
                }
            }
            if (fresh > 0) {
                send(personId, membership.tradeName(), fresh == 1 ? "Tienes 1 aviso nuevo" : "Tienes %d avisos nuevos".formatted(fresh), "/");
            }
            var hour = alerts.settings(businessId).dailySummaryHour();
            if (hour != null && now.getHour() >= hour && seesReports(context) && alerts.markDelivered(businessId, personId, DAILY_SUMMARY, today)) {
                send(personId, membership.tradeName(), "Tu resumen del día está listo", "/reportes");
            }
        }
    }

    private List<UUID> branchesOf(AccessContext context) {
        return context.allBranches() ? alerts.branches(context.businessId()) : List.copyOf(context.branchIds());
    }

    private static boolean seesReports(AccessContext context) {
        return context.owner() || context.has(Permission.REPORT_VIEW);
    }

    private void send(UUID personId, String title, String body, String url) {
        for (var subscription : subscriptions.of(personId)) {
            var outcome = sender.send(subscription, title, body, url);
            if (outcome == Outcome.GONE) {
                subscriptions.forget(subscription.id());
            } else if (outcome == Outcome.DELIVERED) {
                subscriptions.markSent(subscription.id());
            }
        }
    }
}
