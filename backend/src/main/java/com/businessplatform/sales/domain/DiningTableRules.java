package com.businessplatform.sales.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.domain.DiningTableModels.TableLayoutEntry;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

public final class DiningTableRules {

    public static final int MAX_TABLES = 60;
    public static final int MAX_NAME = 30;
    public static final int DEFAULT_TABLES = 6;

    private DiningTableRules() {}

    /** The tables a branch starts with: Mesa 1 to Mesa 6. */
    public static List<String> defaultNames() {
        return IntStream.rangeClosed(1, DEFAULT_TABLES).mapToObj(number -> "Mesa " + number).toList();
    }

    /** Trims the names and checks the layout: at most 60 tables, names of up to 30 letters, none repeated. */
    public static List<TableLayoutEntry> checkLayout(List<TableLayoutEntry> tables) {
        if (tables == null) {
            throw invalid("TABLES_REQUIRED", "Indica las mesas de la sucursal.");
        }
        if (tables.size() > MAX_TABLES) {
            throw invalid("TOO_MANY_TABLES", "Una sucursal puede tener hasta %d mesas.".formatted(MAX_TABLES));
        }
        var seen = new HashSet<String>();
        return tables.stream().map(table -> {
            var name = table == null || table.name() == null ? "" : table.name().strip();
            if (name.isEmpty() || name.length() > MAX_NAME) {
                throw invalid("TABLE_NAME_INVALID", "Cada mesa necesita un nombre de hasta %d letras.".formatted(MAX_NAME));
            }
            if (!seen.add(name.toLowerCase(Locale.ROOT))) {
                throw new DomainException(Kind.CONFLICT, "TABLE_NAME_TAKEN", "Ya hay una mesa llamada %s.".formatted(name));
            }
            return new TableLayoutEntry(table.id(), name);
        }).toList();
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.INVALID, code, message);
    }
}
