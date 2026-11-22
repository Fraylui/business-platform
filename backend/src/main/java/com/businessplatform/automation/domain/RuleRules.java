package com.businessplatform.automation.domain;

import com.businessplatform.automation.domain.RuleModels.ActionKind;
import com.businessplatform.automation.domain.RuleModels.Condition;
import com.businessplatform.automation.domain.RuleModels.Fact;
import com.businessplatform.automation.domain.RuleModels.Operator;
import com.businessplatform.automation.domain.RuleModels.RuleDraft;
import com.businessplatform.automation.domain.RuleModels.Trigger;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Checks rules before they are saved and decides, for one event, whether a rule's conditions hold. */
public final class RuleRules {

    public static final int MAX_CONDITIONS = 3;
    public static final int MAX_NAME = 80;
    public static final int MAX_RULES = 30;
    public static final int DAILY_LIMIT = 50;
    private static final Set<String> METHODS = Set.of("CASH", "YAPE", "PLIN", "CARD", "TRANSFER");
    private static final long MAX_MONEY = 100_000_000_00L;

    private RuleRules() {
    }

    public static RuleDraft validated(RuleDraft draft) {
        if (draft == null || draft.trigger() == null) {
            throw invalid("Elige qué hace que la regla se active.");
        }
        var name = draft.name() == null ? "" : draft.name().strip();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw invalid("Ponle un nombre de hasta %d letras.".formatted(MAX_NAME));
        }
        var conditions = draft.conditions() == null ? List.<Condition>of() : draft.conditions();
        if (conditions.size() > MAX_CONDITIONS) {
            throw invalid("Usa hasta %d condiciones.".formatted(MAX_CONDITIONS));
        }
        var clean = new ArrayList<Condition>();
        for (var condition : conditions) {
            clean.add(validated(draft.trigger(), condition));
        }
        return new RuleDraft(name, draft.trigger(), List.copyOf(clean), draft.action() == null ? ActionKind.NOTIFY : draft.action(), draft.enabled());
    }

    private static Condition validated(Trigger trigger, Condition condition) {
        if (condition == null || condition.fact() == null || condition.operator() == null || condition.value() == null) {
            throw invalid("Completa cada condición.");
        }
        if (!trigger.facts().contains(condition.fact())) {
            throw invalid("%s no se puede usar con %s.".formatted(capitalized(condition.fact().label()), trigger.noun()));
        }
        var value = condition.value().strip();
        switch (condition.fact().kind()) {
            case MONEY -> {
                long cents;
                try {
                    cents = Long.parseLong(value);
                } catch (NumberFormatException exception) {
                    throw invalid("Escribe el monto en números.");
                }
                if (Math.abs(cents) > MAX_MONEY) {
                    throw invalid("El monto es demasiado grande.");
                }
                value = Long.toString(cents);
            }
            case CHOICE -> {
                value = value.toUpperCase(Locale.ROOT);
                if (!METHODS.contains(value) || !(condition.operator() == Operator.EQUALS || condition.operator() == Operator.NOT_EQUALS)) {
                    throw invalid("Elige un medio de pago y compáralo con igual o distinto.");
                }
            }
            case YES_NO -> {
                if (!(value.equals("true") || value.equals("false")) || condition.operator() != Operator.EQUALS) {
                    throw invalid("Elige sí o no.");
                }
            }
        }
        if (condition.operator() == Operator.AT_LEAST_ABSOLUTE && condition.fact().kind() != Fact.Kind.MONEY) {
            throw invalid("Esa comparación es solo para montos.");
        }
        return new Condition(condition.fact(), condition.operator(), value);
    }

    /** Whether every condition holds for this event. A fact the event does not carry never matches. */
    public static boolean matches(List<Condition> conditions, Map<String, Object> payload) {
        for (var condition : conditions) {
            var actual = payload.get(condition.fact().key());
            if (actual == null || !holds(condition, actual)) {
                return false;
            }
        }
        return true;
    }

    private static boolean holds(Condition condition, Object actual) {
        return switch (condition.fact().kind()) {
            case MONEY -> {
                if (!(actual instanceof Number number)) {
                    yield false;
                }
                var amount = number.longValue();
                var expected = Long.parseLong(condition.value());
                yield switch (condition.operator()) {
                    case GREATER_THAN -> amount > expected;
                    case LESS_THAN -> amount < expected;
                    case EQUALS -> amount == expected;
                    case NOT_EQUALS -> amount != expected;
                    case AT_LEAST_ABSOLUTE -> Math.abs(amount) >= Math.abs(expected);
                };
            }
            case CHOICE, YES_NO -> {
                var same = String.valueOf(actual).equalsIgnoreCase(condition.value());
                yield condition.operator() == Operator.NOT_EQUALS ? !same : same;
            }
        };
    }

    /** The rule in one sentence, as the owner reads it in the list. */
    public static String summary(RuleDraft rule) {
        var text = new StringBuilder("Cuando haya ").append(rule.trigger().noun());
        for (var index = 0; index < rule.conditions().size(); index++) {
            text.append(index == 0 ? " y " : ", y ").append(phrase(rule.conditions().get(index)));
        }
        return text.append(", avísame.").toString();
    }

    private static String phrase(Condition condition) {
        var fact = condition.fact().label();
        return switch (condition.fact().kind()) {
            case MONEY -> {
                var amount = money(Long.parseLong(condition.value()));
                yield switch (condition.operator()) {
                    case GREATER_THAN -> "%s sea mayor a %s".formatted(fact, amount);
                    case LESS_THAN -> "%s sea menor a %s".formatted(fact, amount);
                    case EQUALS -> "%s sea %s".formatted(fact, amount);
                    case NOT_EQUALS -> "%s no sea %s".formatted(fact, amount);
                    case AT_LEAST_ABSOLUTE -> "%s sea de %s o más, a favor o en contra".formatted(fact, amount);
                };
            }
            case CHOICE -> "%s %s %s".formatted(fact, condition.operator() == Operator.NOT_EQUALS ? "no sea" : "sea", methodName(condition.value()));
            case YES_NO -> condition.value().equals("true") ? "haya sido sin internet" : "haya sido con internet";
        };
    }

    public static String money(long cents) {
        var soles = Math.abs(cents) / 100;
        var rest = Math.abs(cents) % 100;
        // The same shape as the screens: "S/ 1,234.56", whatever the server's language.
        return String.format(java.util.Locale.ROOT, "%sS/ %,d.%02d", cents < 0 ? "-" : "", soles, rest);
    }

    public static String methodName(String code) {
        return switch (code) {
            case "CASH" -> "efectivo";
            case "YAPE" -> "Yape";
            case "PLIN" -> "Plin";
            case "CARD" -> "tarjeta";
            case "TRANSFER" -> "transferencia";
            default -> code;
        };
    }

    private static String capitalized(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_RULE", message);
    }
}
