package com.businessplatform.automation.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** "When this happens, if that holds, tell me": rules a business builds from closed lists, never from free formulas. */
public final class RuleModels {

    private RuleModels() {
    }

    /** What can start a rule. Each one names the event it listens to and the facts a condition may compare. */
    public enum Trigger {
        SALE_COMPLETED("sale.completed", "una venta", List.of(Fact.TOTAL, Fact.METHOD, Fact.OFFLINE, Fact.CREDIT)),
        SALE_VOIDED("sale.voided", "una anulación", List.of(Fact.TOTAL, Fact.REFUND)),
        RETURN_RECORDED("return.recorded", "una devolución", List.of(Fact.TOTAL, Fact.REFUND)),
        CASH_CLOSED("cash.closed", "un cierre de caja", List.of(Fact.DIFFERENCE, Fact.COUNTED));

        private final String eventType;
        private final String noun;
        private final List<Fact> facts;

        Trigger(String eventType, String noun, List<Fact> facts) {
            this.eventType = eventType;
            this.noun = noun;
            this.facts = facts;
        }

        public String eventType() {
            return eventType;
        }

        public String noun() {
            return noun;
        }

        public List<Fact> facts() {
            return facts;
        }

        public static Trigger ofEvent(String eventType) {
            for (var trigger : values()) {
                if (trigger.eventType.equals(eventType)) {
                    return trigger;
                }
            }
            return null;
        }
    }

    /** A fact an event carries, with the key it has in the event and how it reads to a person. */
    public enum Fact {
        TOTAL("totalCents", Kind.MONEY, "el monto"),
        REFUND("refundCents", Kind.MONEY, "lo devuelto en dinero"),
        CREDIT("creditCents", Kind.MONEY, "lo fiado"),
        DIFFERENCE("differenceCents", Kind.MONEY, "la diferencia de caja"),
        COUNTED("countedCents", Kind.MONEY, "el dinero contado"),
        METHOD("method", Kind.CHOICE, "el medio de pago"),
        OFFLINE("offline", Kind.YES_NO, "si fue sin internet");

        private final String key;
        private final Kind kind;
        private final String label;

        Fact(String key, Kind kind, String label) {
            this.key = key;
            this.kind = kind;
            this.label = label;
        }

        public String key() {
            return key;
        }

        public Kind kind() {
            return kind;
        }

        public String label() {
            return label;
        }

        public enum Kind { MONEY, CHOICE, YES_NO }
    }

    public enum Operator { GREATER_THAN, LESS_THAN, EQUALS, NOT_EQUALS, AT_LEAST_ABSOLUTE }

    /** One comparison. Money values are in cents; a choice is its code, such as "CASH"; yes or no is "true" or "false". */
    public record Condition(Fact fact, Operator operator, String value) {}

    public enum ActionKind { NOTIFY }

    public record RuleDraft(String name, Trigger trigger, List<Condition> conditions, ActionKind action, boolean enabled) {}

    public record RuleView(UUID id, String name, Trigger trigger, List<Condition> conditions, ActionKind action, boolean enabled, int version, String summary) {}

    public enum RunOutcome { NOTIFIED, NOT_MATCHED, OVER_DAILY_LIMIT }

    public record RunView(UUID id, UUID ruleId, String ruleName, UUID eventId, String eventType, RunOutcome outcome, String detail, Instant ranAt) {}

    public record NoticeView(UUID id, UUID ruleId, String title, String body, Instant createdAt) {}

    /** The facts of one event, as read from its payload. */
    public record Facts(Map<String, Object> values) {}
}
