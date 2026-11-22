package com.businessplatform.automation.application;

import com.businessplatform.automation.domain.RuleModels.Trigger;
import com.businessplatform.automation.domain.RuleRules;
import java.util.Map;

/** What a notice says, in the owner's words, built only from the amounts an event carries. */
final class RuleTexts {

    private RuleTexts() {
    }

    static String body(Trigger trigger, Map<String, Object> payload) {
        return switch (trigger) {
            case SALE_COMPLETED -> "Venta de %s%s%s.".formatted(
                    money(payload, "totalCents"),
                    payload.get("method") == null ? "" : " en " + RuleRules.methodName(String.valueOf(payload.get("method"))),
                    Boolean.TRUE.equals(payload.get("offline")) ? ", hecha sin internet" : "");
            case SALE_VOIDED -> "Se anuló una venta de %s.".formatted(money(payload, "totalCents"));
            case RETURN_RECORDED -> "Devolución de %s; se devolvió %s en dinero.".formatted(money(payload, "totalCents"), money(payload, "refundCents"));
            case CASH_CLOSED -> {
                var difference = number(payload, "differenceCents");
                yield difference == 0
                        ? "La caja cerró cuadrada con %s.".formatted(money(payload, "countedCents"))
                        : "La caja cerró con %s %s.".formatted(RuleRules.money(Math.abs(difference)), difference > 0 ? "de más" : "de menos");
            }
        };
    }

    private static String money(Map<String, Object> payload, String key) {
        return RuleRules.money(number(payload, key));
    }

    private static long number(Map<String, Object> payload, String key) {
        return payload.get(key) instanceof Number value ? value.longValue() : 0;
    }
}
