package com.businessplatform.fields.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.fields.domain.FieldModels.FieldDraft;
import com.businessplatform.fields.domain.FieldModels.FieldType;
import com.businessplatform.fields.domain.FieldModels.FieldView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Checks field definitions and the values a record gives them, so nothing a type cannot hold is ever saved. */
public final class FieldRules {

    public static final int MAX_FIELDS = 20;
    public static final int MAX_LABEL = 40;
    public static final int MAX_OPTIONS = 30;
    public static final int MAX_OPTION = 40;
    public static final int MAX_TEXT = 200;

    private FieldRules() {
    }

    public static FieldDraft validated(FieldDraft draft) {
        if (draft == null || draft.type() == null) {
            throw invalid("Elige qué tipo de dato es.");
        }
        var label = draft.label() == null ? "" : draft.label().strip().replaceAll("\\s+", " ");
        if (label.isEmpty() || label.length() > MAX_LABEL) {
            throw invalid("Ponle un nombre de hasta %d letras.".formatted(MAX_LABEL));
        }
        var options = new ArrayList<String>();
        if (draft.type() == FieldType.CHOICE) {
            var seen = new HashSet<String>();
            for (var option : draft.options() == null ? List.<String>of() : draft.options()) {
                var clean = option == null ? "" : option.strip();
                if (clean.isEmpty()) {
                    continue;
                }
                if (clean.length() > MAX_OPTION) {
                    throw invalid("Cada opción puede tener hasta %d letras.".formatted(MAX_OPTION));
                }
                if (seen.add(clean.toLowerCase(Locale.ROOT))) {
                    options.add(clean);
                }
            }
            if (options.size() < 2 || options.size() > MAX_OPTIONS) {
                throw invalid("Una lista necesita entre 2 y %d opciones.".formatted(MAX_OPTIONS));
            }
        }
        return new FieldDraft(label, draft.type(), List.copyOf(options), draft.required());
    }

    /**
     * The values to save for one record, cleaned and checked against each field. A blank value clears the field;
     * required fields cannot be cleared. Values for fields that do not exist are refused.
     */
    public static Map<UUID, String> validatedValues(List<FieldView> fields, Map<UUID, String> given) {
        var byId = new LinkedHashMap<UUID, FieldView>();
        fields.stream().filter(field -> !field.archived()).forEach(field -> byId.put(field.id(), field));
        var clean = new LinkedHashMap<UUID, String>();
        for (var entry : (given == null ? Map.<UUID, String>of() : given).entrySet()) {
            var field = byId.get(entry.getKey());
            if (field == null) {
                throw invalid("Uno de los datos ya no existe. Recarga la página.");
            }
            var value = entry.getValue() == null ? "" : entry.getValue().strip();
            clean.put(field.id(), value.isEmpty() ? "" : checked(field, value));
        }
        return clean;
    }

    /** The required fields this record would leave empty. */
    public static List<String> missingRequired(List<FieldView> fields, Map<UUID, String> values) {
        return fields.stream()
                .filter(field -> field.required() && !field.archived())
                .filter(field -> values.getOrDefault(field.id(), "").isEmpty())
                .map(FieldView::label)
                .toList();
    }

    private static String checked(FieldView field, String value) {
        return switch (field.type()) {
            case TEXT -> {
                if (value.length() > MAX_TEXT) {
                    throw invalid("%s puede tener hasta %d letras.".formatted(field.label(), MAX_TEXT));
                }
                yield value;
            }
            case NUMBER -> {
                try {
                    var number = new BigDecimal(value.replace(',', '.'));
                    if (number.abs().compareTo(new BigDecimal("1000000000")) >= 0 || number.scale() > 3) {
                        throw invalid("%s: escribe un número con hasta 3 decimales.".formatted(field.label()));
                    }
                    yield number.stripTrailingZeros().toPlainString();
                } catch (NumberFormatException exception) {
                    throw invalid("%s: escribe un número.".formatted(field.label()));
                }
            }
            case DATE -> {
                try {
                    yield LocalDate.parse(value).toString();
                } catch (DateTimeParseException exception) {
                    throw invalid("%s: elige una fecha.".formatted(field.label()));
                }
            }
            case CHOICE -> field.options().stream()
                    .filter(option -> option.equalsIgnoreCase(value))
                    .findFirst()
                    .orElseThrow(() -> invalid("%s: elige una de las opciones.".formatted(field.label())));
            case YES_NO -> {
                if (!value.equals("true") && !value.equals("false")) {
                    throw invalid("%s: elige sí o no.".formatted(field.label()));
                }
                yield value;
            }
        };
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_CUSTOM_FIELD", message);
    }
}
