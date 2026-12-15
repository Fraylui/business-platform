package com.businessplatform.sales.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.domain.FoodModels.TakeawayName;
import com.businessplatform.sales.domain.TableOrderModels.RoundLineRequest;
import java.util.List;

public final class TableOrderRules {

    public static final int MAX_LINES = 150;
    public static final int MAX_NOTE = 120;
    public static final int MAX_CUSTOMER_NAME = 60;
    public static final int MAX_REASON = 120;
    private static final long MAX_QUANTITY = 1_000_000_000L;

    private TableOrderRules() {}

    public static String code(long number) {
        return "C-%06d".formatted(number);
    }

    /** A round brings at least one dish, each with a positive quantity, and the order never passes 150 lines. */
    public static List<RoundLineRequest> checkRound(List<RoundLineRequest> lines, int linesSoFar) {
        if (lines == null || lines.isEmpty()) {
            throw invalid("ROUND_EMPTY", "Agrega al menos un plato.");
        }
        if (linesSoFar + lines.size() > MAX_LINES) {
            throw invalid("ORDER_TOO_LONG", "Una cuenta puede tener hasta %d platos. Cobra esta y abre otra.".formatted(MAX_LINES));
        }
        for (var line : lines) {
            if (line == null || line.productId() == null) {
                throw invalid("PRODUCT_REQUIRED", "Elige el plato de cada línea.");
            }
            if (line.quantity() <= 0 || line.quantity() > MAX_QUANTITY) {
                throw invalid("QUANTITY_INVALID", "Cada plato necesita una cantidad mayor que cero.");
            }
        }
        return lines;
    }

    /** The kitchen note, trimmed; blank is no note. */
    public static String note(String note) {
        return optionalText(note, MAX_NOTE, "NOTE_TOO_LONG", "La nota puede tener hasta %d letras.".formatted(MAX_NOTE));
    }

    /** The name a takeaway is called by, as the business asks for it. */
    public static String customerName(String name, TakeawayName rule) {
        var clean = rule == TakeawayName.NEVER ? null
                : optionalText(name, MAX_CUSTOMER_NAME, "NAME_TOO_LONG", "El nombre puede tener hasta %d letras.".formatted(MAX_CUSTOMER_NAME));
        if (clean == null && rule == TakeawayName.ALWAYS) {
            throw invalid("CUSTOMER_NAME_REQUIRED", "Escribe el nombre para llamar al cliente.");
        }
        return clean;
    }

    public static String reason(String reason) {
        var clean = optionalText(reason, MAX_REASON, "REASON_TOO_LONG", "El motivo puede tener hasta %d letras.".formatted(MAX_REASON));
        if (clean == null) {
            throw invalid("REASON_REQUIRED", "Escribe por qué se anula el plato.");
        }
        return clean;
    }

    private static String optionalText(String text, int max, String code, String message) {
        if (text == null || text.isBlank()) {
            return null;
        }
        var clean = text.strip();
        if (clean.length() > max) {
            throw invalid(code, message);
        }
        return clean;
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.INVALID, code, message);
    }
}
