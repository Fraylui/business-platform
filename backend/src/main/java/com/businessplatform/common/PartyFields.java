package com.businessplatform.common;

import com.businessplatform.common.DomainException.Kind;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cleans and checks the fields that identify a person or business in Peru, the same way for customers and suppliers.
 * Each part of a name stays in its own field; nothing here joins them.
 */
public final class PartyFields {

    /** DNI for Peruvians, RUC for businesses and CE for foreign residents. */
    public enum DocumentKind {
        DNI,
        RUC,
        CE
    }

    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern PHONE = Pattern.compile("^9\\d{8}$");
    private static final Pattern DNI = Pattern.compile("^\\d{8}$");
    private static final Pattern RUC = Pattern.compile("^(10|15|17|20)\\d{9}$");
    private static final Pattern CE = Pattern.compile("^[A-Z0-9]{8,12}$");

    private PartyFields() {}

    /** Trimmed, with single spaces, or null when nothing was typed. */
    public static String text(String value) {
        if (value == null) {
            return null;
        }
        var clean = SPACES.matcher(value.strip()).replaceAll(" ");
        return clean.isEmpty() ? null : clean;
    }

    /** A required part of a name, such as first names or a legal name. */
    public static String requiredName(String value, int max, String message) {
        var clean = text(value);
        if (clean == null || clean.length() > max) {
            throw invalidName(message);
        }
        return clean;
    }

    /** An optional part of a name, such as a surname or a trade name. */
    public static String optionalName(String value, int max, String label) {
        var clean = text(value);
        if (clean != null && clean.length() > max) {
            throw invalidName("%s puede tener hasta %d letras.".formatted(label, max));
        }
        return clean;
    }

    /** A Peruvian mobile without spaces, or null when none was given. */
    public static String phone(String value) {
        var clean = compact(value);
        if (clean != null && !PHONE.matcher(clean).matches()) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PHONE", "El celular debe tener 9 números y empezar con 9.");
        }
        return clean;
    }

    /** The document number in capitals, or null when none was given. A number always needs its kind. */
    public static String documentNumber(DocumentKind kind, String value) {
        var clean = compact(value);
        if (clean == null) {
            return null;
        }
        var number = clean.toUpperCase(Locale.ROOT);
        var valid = kind != null && switch (kind) {
            case DNI -> DNI.matcher(number).matches();
            case RUC -> RUC.matcher(number).matches();
            case CE -> CE.matcher(number).matches();
        };
        if (!valid) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_DOCUMENT", "Revisa el tipo y el número de documento.");
        }
        return number;
    }

    public static String note(String value, int max) {
        var clean = text(value);
        if (clean != null && clean.length() > max) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_NOTE", "La nota puede tener hasta %d letras.".formatted(max));
        }
        return clean;
    }

    private static String compact(String value) {
        if (value == null) {
            return null;
        }
        var clean = SPACES.matcher(value).replaceAll("");
        return clean.isEmpty() ? null : clean;
    }

    private static DomainException invalidName(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_NAME", message);
    }
}
