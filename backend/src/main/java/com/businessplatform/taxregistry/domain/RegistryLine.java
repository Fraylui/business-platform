package com.businessplatform.taxregistry.domain;

import com.businessplatform.taxregistry.RucRegistry.Taxpayer;
import java.util.ArrayList;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads one line of SUNAT's reduced registry: RUC | name | status | domicile | ubigeo | street type | street | zone
 * code | zone type | number | interior | lot | department | block | kilometre |. Empty parts are "-".
 */
public final class RegistryLine {

    private static final Pattern RUC = Pattern.compile("\\d{11}");
    private static final Pattern UBIGEO = Pattern.compile("\\d{6}");
    private static final int MAX_TEXT = 300;

    private RegistryLine() {
    }

    /** The taxpayer on this line, or empty when it is the header, malformed, or no longer active. */
    public static Optional<Taxpayer> parse(String line) {
        if (line == null) {
            return Optional.empty();
        }
        var fields = line.split("\\|", -1);
        if (fields.length < 5 || !RUC.matcher(fields[0].strip()).matches() || !"ACTIVO".equals(fields[2].strip())) {
            return Optional.empty();
        }
        var name = clean(fields[1]);
        if (name == null) {
            return Optional.empty();
        }
        var ubigeo = clean(fields[4]);
        return Optional.of(new Taxpayer(fields[0].strip(), name, clean(fields[3]), ubigeo != null && UBIGEO.matcher(ubigeo).matches() ? ubigeo : null,
                address(fields)));
    }

    /** Street type and name, number, interior, lot, department, block, kilometre and zone, as one line people read. */
    static String address(String[] fields) {
        var parts = new ArrayList<String>();
        var street = join(part(fields, 5), part(fields, 6));
        if (street != null) {
            parts.add(street);
        }
        add(parts, "", part(fields, 9));
        add(parts, "Int. ", part(fields, 10));
        add(parts, "Lt. ", part(fields, 11));
        add(parts, "Dpto. ", part(fields, 12));
        add(parts, "Mz. ", part(fields, 13));
        add(parts, "Km. ", part(fields, 14));
        var zone = join(part(fields, 8), part(fields, 7));
        if (zone != null) {
            parts.add(zone);
        }
        if (parts.isEmpty()) {
            return null;
        }
        var text = String.join(" ", parts);
        return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
    }

    private static void add(ArrayList<String> parts, String label, String value) {
        if (value != null) {
            parts.add(label + value);
        }
    }

    private static String part(String[] fields, int index) {
        return index < fields.length ? clean(fields[index]) : null;
    }

    private static String join(String first, String second) {
        if (first == null) {
            return second;
        }
        return second == null ? first : first + " " + second;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        var text = value.strip().replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ");
        if (text.isEmpty() || "-".equals(text)) {
            return null;
        }
        return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
    }
}
