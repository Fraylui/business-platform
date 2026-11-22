package com.businessplatform.automation.application;

import com.businessplatform.automation.application.port.RuleNotifier;
import com.businessplatform.automation.application.port.RuleStore;
import com.businessplatform.automation.domain.RuleModels.RuleView;
import com.businessplatform.automation.domain.RuleModels.RunOutcome;
import com.businessplatform.automation.domain.RuleModels.Trigger;
import com.businessplatform.automation.domain.RuleRules;
import com.businessplatform.event.BusinessEvent;
import com.businessplatform.event.EventConsumer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Runs the business's rules on each event. It works inside the event's transaction, so the run, the notice and the
 * reading position are saved together; the phone notification goes out only after that.
 */
@Service
public class RuleEngine implements EventConsumer {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final String PUSH_BODY = "Tu regla avisó. Ábrelo para ver el detalle.";

    private final RuleStore store;
    private final RuleNotifier notifier;
    private final Clock clock;

    public RuleEngine(RuleStore store, RuleNotifier notifier, Clock clock) {
        this.store = store;
        this.notifier = notifier;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "automation";
    }

    @Override
    public void handle(UUID businessId, BusinessEvent event) {
        var trigger = Trigger.ofEvent(event.type());
        if (trigger == null) {
            return;
        }
        for (var rule : store.enabledFor(businessId, trigger)) {
            if (RuleRules.matches(rule.conditions(), event.payload())) {
                act(businessId, rule, event);
            }
        }
    }

    private void act(UUID businessId, RuleView rule, BusinessEvent event) {
        var startOfDay = LocalDate.now(clock.withZone(BUSINESS_ZONE)).atStartOfDay(BUSINESS_ZONE).toInstant();
        if (store.notifiedSince(businessId, rule.id(), startOfDay) >= RuleRules.DAILY_LIMIT) {
            store.recordRun(businessId, rule.id(), event.id(), RunOutcome.OVER_DAILY_LIMIT, "Llegó al tope de %d avisos de hoy.".formatted(RuleRules.DAILY_LIMIT));
            return;
        }
        var body = RuleTexts.body(rule.trigger(), event.payload());
        if (store.recordRun(businessId, rule.id(), event.id(), RunOutcome.NOTIFIED, body)) {
            store.addNotice(businessId, rule.id(), event.id(), rule.name(), body);
            // The phone shows no amounts or names, like every other alert: the detail waits inside Avisos.
            notifier.tellOwnersAfterCommit(businessId, rule.name(), PUSH_BODY);
        }
    }
}
