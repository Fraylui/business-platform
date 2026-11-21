package com.businessplatform.report.domain;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A file Excel opens well in Peru: UTF-8 with its mark so accents show right, commas between fields, a dot for decimals
 * and quotes only around fields that need them.
 */
public final class Csv {

    private Csv() {}

    /** The mark that tells Excel the file is UTF-8, so accents show right. */
    public static final byte[] START = "﻿".getBytes(StandardCharsets.UTF_8);

    public static byte[] of(List<String> header, List<List<String>> rows) {
        var text = new StringBuilder("﻿").append(line(header));
        rows.forEach(row -> text.append(line(row)));
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static String money(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    /** Thousandths of a unit, without trailing zeros: 2000 is "2", 1500 is "1.5". */
    public static String quantity(long thousandths) {
        var value = BigDecimal.valueOf(thousandths, 3).stripTrailingZeros();
        return value.scale() < 0 ? value.setScale(0).toPlainString() : value.toPlainString();
    }

    /** One row, ending in the line break Excel expects. */
    public static String line(List<String> fields) {
        return fields.stream().map(Csv::field).collect(Collectors.joining(",")) + "\r\n";
    }

    /** Formula-looking text is prefixed so a spreadsheet never runs it. */
    private static String field(String value) {
        var text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 && !text.matches("-?\\d+(\\.\\d+)?")) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
