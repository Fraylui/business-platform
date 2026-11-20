package com.businessplatform.inventory.domain;

import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reads the product sheet a business fills in Excel and saves as CSV. Excel in Spanish separates columns with a semicolon
 * and writes decimals with a comma, so both separators and both decimal marks are read. Nothing here touches the database:
 * it only says, row by row, what each line means or what is wrong with it.
 */
public final class ProductImport {

    public static final int MAX_ROWS = 2_000;
    public static final int MAX_CHARACTERS = 1_000_000;
    private static final long ONE = 1_000;

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    /** "1,250" or "1.000": one separator followed by exactly three digits, with a whole part other than zero. */
    private static final Pattern AMBIGUOUS = Pattern.compile("^[1-9]\\d{0,2}[.,]\\d{3}$");
    private static final Pattern SCIENTIFIC = Pattern.compile("^\\d+([.,]\\d+)?[eE]\\+?\\d+$");
    private static final Pattern NUMBER = Pattern.compile("^\\d+([.,]\\d+)?$");

    /** One product as written in the sheet. Quantities are in thousandths of the unit, money in cents. */
    public record Row(
            int line,
            String name,
            String brand,
            String lineName,
            StockUnit unit,
            long priceCents,
            String barcode,
            long openingStock,
            Long unitCostCents,
            long minimumStock) {}

    public record Problem(int line, String message) {}

    public record Parsed(List<Row> rows, List<Problem> problems) {}

    /** The columns of the template, in order. Only Nombre and Precio are required. */
    public static final List<String> COLUMNS = List.of(
            "Nombre", "Marca", "Línea", "Unidad", "Precio", "Código de barras", "Stock inicial", "Costo unitario", "Stock mínimo");

    private ProductImport() {}

    public static Parsed parse(String content) {
        if (content == null || content.isBlank()) {
            return new Parsed(List.of(), List.of(new Problem(0, "El archivo está vacío.")));
        }
        if (content.length() > MAX_CHARACTERS) {
            return new Parsed(List.of(), List.of(new Problem(0, "El archivo es muy grande. Divídelo en partes de hasta 2 000 productos.")));
        }
        var text = content.startsWith("﻿") ? content.substring(1) : content;
        var records = records(text);
        var separator = separatorOf(records.getFirst().text());
        var header = split(records.getFirst().text(), separator);
        var columns = columnsOf(header);
        if (!columns.containsKey("nombre") || !columns.containsKey("precio")) {
            return new Parsed(List.of(), List.of(new Problem(1, "La primera fila debe tener los títulos de la plantilla, al menos Nombre y Precio.")));
        }
        var rows = new ArrayList<Row>();
        var problems = new ArrayList<Problem>();
        for (var record : records.subList(1, records.size())) {
            if (record.text().isBlank()) {
                continue;
            }
            if (rows.size() + problems.size() >= MAX_ROWS) {
                problems.add(new Problem(record.line(), "Hay más de 2 000 productos. Divide el archivo en partes."));
                break;
            }
            var cells = split(record.text(), separator);
            try {
                rows.add(row(record.line(), cells, columns));
            } catch (IllegalArgumentException problem) {
                problems.add(new Problem(record.line(), problem.getMessage()));
            } catch (ArithmeticException tooLarge) {
                problems.add(new Problem(record.line(), "Revisa esta fila: hay un número demasiado grande."));
            }
        }
        if (rows.isEmpty() && problems.isEmpty()) {
            problems.add(new Problem(0, "El archivo no tiene productos debajo de los títulos."));
        }
        return new Parsed(List.copyOf(rows), List.copyOf(problems));
    }

    private static Row row(int line, List<String> cells, Map<String, Integer> columns) {
        var name = cell(cells, columns, "nombre");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Falta el nombre.");
        }
        var unit = unitOf(cell(cells, columns, "unidad"));
        var price = money(cell(cells, columns, "precio"), "el precio");
        if (price == null || price <= 0) {
            throw new IllegalArgumentException("Falta el precio de %s.".formatted(name));
        }
        var stock = quantity(cell(cells, columns, "stock inicial"), unit, "el stock inicial");
        var minimum = quantity(cell(cells, columns, "stock minimo"), unit, "el stock mínimo");
        var cost = money(cell(cells, columns, "costo unitario"), "el costo");
        var barcode = barcodeOf(cell(cells, columns, "codigo de barras"));
        return new Row(
                line, name, blankToNull(cell(cells, columns, "marca")), blankToNull(cell(cells, columns, "linea")), unit, price,
                blankToNull(barcode), stock, cost, minimum);
    }

    /**
     * Excel turns a long code into a number like 7,75127E+12 and loses leading zeros. A code written as ="0123" keeps it as
     * text, so that form is unwrapped; a number in scientific notation is reported, never guessed.
     */
    static String barcodeOf(String value) {
        var text = value.strip();
        if (text.startsWith("=")) {
            // ="0123" as Excel writes text, or =0123 once the cell quotes were read.
            text = text.substring(1).replace("\"", "").strip();
        }
        if (SCIENTIFIC.matcher(text).matches()) {
            throw new IllegalArgumentException(
                    "Excel convirtió el código de barras en número (%s). Da formato de Texto a esa columna y vuelve a escribirlo.".formatted(text));
        }
        return text;
    }

    private static StockUnit unitOf(String value) {
        return switch (plain(value)) {
            case "", "und", "unidad", "unidades", "u", "un", "unid" -> StockUnit.UNIT;
            case "kg", "kilo", "kilos", "kilogramo", "kilogramos" -> StockUnit.KILOGRAM;
            case "l", "lt", "litro", "litros" -> StockUnit.LITER;
            case "m", "metro", "metros" -> StockUnit.METER;
            default -> throw new IllegalArgumentException("La unidad «%s» no se reconoce. Usa und, kg, l o m.".formatted(value));
        };
    }

    /** "4.50", "4,50", "S/ 4.50" or "1,250.00" are all read as soles; the result is in cents. */
    static Long money(String value, String what) {
        var number = decimal(value.replaceFirst("(?i)^s/\\.?\\s*", ""), what);
        if (number == null) {
            return null;
        }
        if (number.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Revisa %s: usa hasta dos decimales.".formatted(what));
        }
        return number.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
    }

    /** Whole units for what is counted; up to three decimals for what is weighed or measured. */
    static long quantity(String value, StockUnit unit, String what) {
        var number = decimal(value, what);
        if (number == null) {
            return 0;
        }
        if (unit == StockUnit.UNIT && number.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Revisa %s: lo que se cuenta por unidad va sin decimales.".formatted(what));
        }
        if (number.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException("Revisa %s: usa hasta tres decimales.".formatted(what));
        }
        return number.multiply(BigDecimal.valueOf(ONE)).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
    }

    private static BigDecimal decimal(String value, String what) {
        var clean = value.replace(" ", "");
        if (clean.isEmpty()) {
            return null;
        }
        var lastDot = clean.lastIndexOf('.');
        var lastComma = clean.lastIndexOf(',');
        if (lastDot >= 0 && lastComma >= 0) {
            // Both marks: the last one is the decimal mark and the other separates thousands.
            clean = lastDot > lastComma ? clean.replace(",", "") : clean.replace(".", "").replace(',', '.');
        } else {
            if (AMBIGUOUS.matcher(clean).matches()) {
                throw new IllegalArgumentException(
                        "Revisa %s: «%s» puede ser miles o decimales. Escríbelo sin separador de miles (1250) o con decimales (1250,00).".formatted(what, value));
            }
            clean = clean.replace(',', '.');
        }
        if (!NUMBER.matcher(clean).matches()) {
            throw new IllegalArgumentException("Revisa %s: «%s» no es un número.".formatted(what, value));
        }
        return new BigDecimal(clean);
    }

    /** One line of the sheet as Excel meant it, with the physical line where it starts. */
    record Record(int line, String text) {}

    /** Splits the text into rows, keeping a line break that sits inside quotes as part of its cell. */
    static List<Record> records(String text) {
        var records = new ArrayList<Record>();
        var current = new StringBuilder();
        var quoted = false;
        var line = 1;
        var start = 1;
        for (var index = 0; index < text.length(); index += 1) {
            var character = text.charAt(index);
            if (character == '"') {
                quoted = !quoted;
            }
            if (character == '\n' && !quoted) {
                var row = current.toString();
                records.add(new Record(start, row.endsWith("\r") ? row.substring(0, row.length() - 1) : row));
                current.setLength(0);
                line += 1;
                start = line;
                continue;
            }
            if (character == '\n') {
                line += 1;
            }
            current.append(character);
        }
        records.add(new Record(start, current.toString()));
        return records;
    }

    private static char separatorOf(String header) {
        return header.chars().filter(character -> character == ';').count() >= header.chars().filter(character -> character == ',').count() ? ';' : ',';
    }

    /** Splits one line, honoring quotes as Excel writes them: a quoted cell may hold the separator and doubled quotes. */
    static List<String> split(String line, char separator) {
        var cells = new ArrayList<String>();
        var current = new StringBuilder();
        var quoted = false;
        for (var index = 0; index < line.length(); index += 1) {
            var character = line.charAt(index);
            if (quoted) {
                if (character == '"' && index + 1 < line.length() && line.charAt(index + 1) == '"') {
                    current.append('"');
                    index += 1;
                } else if (character == '"') {
                    quoted = false;
                } else {
                    current.append(character);
                }
            } else if (character == '"') {
                quoted = true;
            } else if (character == separator) {
                cells.add(current.toString().strip());
                current.setLength(0);
            } else {
                current.append(character);
            }
        }
        cells.add(current.toString().strip());
        return cells;
    }

    private static Map<String, Integer> columnsOf(List<String> header) {
        var columns = new HashMap<String, Integer>();
        for (var index = 0; index < header.size(); index += 1) {
            columns.putIfAbsent(plain(header.get(index)), index);
        }
        return columns;
    }

    private static String cell(List<String> cells, Map<String, Integer> columns, String column) {
        var index = columns.get(column);
        return index == null || index >= cells.size() ? "" : cells.get(index).strip();
    }

    private static String plain(String value) {
        return ACCENTS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT).strip();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
