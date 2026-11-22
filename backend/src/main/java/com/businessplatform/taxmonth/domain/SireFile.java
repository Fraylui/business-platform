package com.businessplatform.taxmonth.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

/**
 * A SIRE proposal as SUNAT's portal lets it be downloaded: pipe-separated text, with or without a row of titles, in
 * UTF-8 or Windows-1252, alone or inside a zip. Only the fields the comparison needs are read; anything not understood
 * is refused with a clear message instead of guessed.
 */
public record SireFile(Book book, String ruc, YearMonth period, List<Entry> entries) {

    public enum Book { RCE, RVIE }

    /** One receipt in SUNAT's records. Amounts in cents; {@code counterpartDoc} is the supplier's RUC or the customer's document. */
    public record Entry(String docType, String series, long number, LocalDate issued, String counterpartDoc, String counterpartName,
                        long taxCents, long totalCents, String currency) {}

    public static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_ENTRIES = 50_000;
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final Pattern RUC = Pattern.compile("\\d{11}");
    private static final Pattern PERIOD = Pattern.compile("\\d{4}(0[1-9]|1[0-2])(00)?");
    private static final Pattern AMOUNT = Pattern.compile("-?\\d{1,12}(\\.\\d{1,4})?");

    /** Field positions, counted from 1 as SUNAT's formats count them. */
    private record Layout(int minFields, int number, int counterpartDoc, int counterpartName, int[] tax, int total, int currency) {}

    private static final Layout RCE = new Layout(26, 10, 13, 14, new int[] {16, 18, 20}, 25, 26);
    private static final Layout RVIE = new Layout(27, 9, 12, 13, new int[] {17, 18}, 26, 27);

    public static SireFile read(String fileName, byte[] content) {
        if (content == null || content.length == 0) {
            throw invalid("El archivo está vacío.");
        }
        if (content.length > MAX_BYTES) {
            throw invalid("El archivo pesa más de 5 MB. Descarga solo el mes que quieres comparar.");
        }
        var texts = new ArrayList<Named>();
        if (content.length > 1 && content[0] == 'P' && content[1] == 'K') {
            unzip(content, texts);
        } else {
            texts.add(new Named(fileName == null ? "" : fileName, decode(content)));
        }
        SireFile result = null;
        for (var text : texts) {
            var file = parse(text.name(), text.text());
            if (result == null) {
                result = file;
            } else if (result.book() != file.book() || !result.ruc().equals(file.ruc()) || !result.period().equals(file.period())) {
                throw invalid("El .zip mezcla registros, RUC o meses distintos. Sube un solo registro de un solo mes.");
            } else {
                var all = new ArrayList<>(result.entries());
                all.addAll(file.entries());
                result = new SireFile(result.book(), result.ruc(), result.period(), List.copyOf(all));
            }
        }
        return result;
    }

    private record Named(String name, String text) {}

    private static void unzip(byte[] content, List<Named> texts) {
        long total = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.isDirectory() || !entry.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) {
                    continue;
                }
                // Read with a cap: a small zip must not unfold into something huge.
                var bytes = zip.readNBytes(MAX_BYTES * 4 + 1);
                total += bytes.length;
                if (bytes.length > MAX_BYTES * 4 || total > MAX_BYTES * 4) {
                    throw invalid("El contenido del .zip es demasiado grande.");
                }
                var name = entry.getName();
                texts.add(new Named(name.substring(name.lastIndexOf('/') + 1), decode(bytes)));
            }
        } catch (IOException exception) {
            throw invalid("No se pudo abrir el .zip. Descárgalo otra vez del portal SIRE.");
        }
        if (texts.isEmpty()) {
            throw invalid("El .zip no trae ningún archivo .txt del SIRE.");
        }
    }

    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException exception) {
            return new String(bytes, WINDOWS_1252);
        }
    }

    static SireFile parse(String fileName, String text) {
        var lines = text.replace("﻿", "").split("\\r?\\n");
        Book book = null;
        List<String[]> rows = new ArrayList<>();
        for (var line : lines) {
            if (line.isBlank()) {
                continue;
            }
            var fields = line.split("\\|", -1);
            if (!Character.isDigit(fields[0].strip().isEmpty() ? 'x' : fields[0].strip().charAt(0))) {
                // A row of titles: in the purchases record the ninth title is the year of the customs document.
                if (book == null && fields.length > 9) {
                    book = fields[8].strip().equalsIgnoreCase("Año") || fields[8].strip().equalsIgnoreCase("Ano") ? Book.RCE : Book.RVIE;
                }
                continue;
            }
            rows.add(fields);
            if (rows.size() > MAX_ENTRIES) {
                throw invalid("El archivo tiene demasiadas filas para un mes.");
            }
        }
        if (book == null) {
            book = bookFromName(fileName);
        }
        if (rows.isEmpty()) {
            throw invalid("El archivo no trae comprobantes.");
        }
        var layout = book == Book.RCE ? RCE : RVIE;
        String ruc = null;
        YearMonth period = null;
        var entries = new ArrayList<Entry>();
        var lineNumber = 0;
        for (var fields : rows) {
            lineNumber++;
            if (fields.length < layout.minFields()) {
                throw invalid("La fila %d tiene %d campos y el %s trae al menos %d. ¿Es el archivo de la propuesta del SIRE?"
                        .formatted(lineNumber, fields.length, book == Book.RCE ? "registro de compras" : "registro de ventas", layout.minFields()));
            }
            var rowRuc = field(fields, 1);
            var rowPeriod = field(fields, 3);
            if (!RUC.matcher(rowRuc).matches() || !PERIOD.matcher(rowPeriod).matches()) {
                throw invalid("La fila %d no tiene un RUC o un periodo válidos.".formatted(lineNumber));
            }
            var thisPeriod = YearMonth.of(Integer.parseInt(rowPeriod.substring(0, 4)), Integer.parseInt(rowPeriod.substring(4, 6)));
            if (ruc == null) {
                ruc = rowRuc;
                period = thisPeriod;
            } else if (!ruc.equals(rowRuc) || !period.equals(thisPeriod)) {
                throw invalid("El archivo mezcla RUC o meses distintos. Sube un solo mes.");
            }
            long tax = 0;
            for (var position : layout.tax()) {
                tax += cents(field(fields, position), lineNumber);
            }
            entries.add(new Entry(field(fields, 7), field(fields, 8).toUpperCase(Locale.ROOT), number(field(fields, layout.number()), lineNumber),
                    day(field(fields, 5), lineNumber), field(fields, layout.counterpartDoc()), field(fields, layout.counterpartName()), tax,
                    cents(field(fields, layout.total()), lineNumber), field(fields, layout.currency()).toUpperCase(Locale.ROOT)));
        }
        return new SireFile(book, ruc, period, List.copyOf(entries));
    }

    /** SUNAT names the files LE + RUC + year and month + 00 + book code (080400 purchases, 140400 sales) + ... */
    private static Book bookFromName(String fileName) {
        var name = fileName == null ? "" : fileName.toUpperCase(Locale.ROOT);
        if (name.contains("RCE") || name.matches("LE\\d{11}\\d{6}\\d{2}0804.*")) {
            return Book.RCE;
        }
        if (name.contains("RVIE") || name.matches("LE\\d{11}\\d{6}\\d{2}1404.*")) {
            return Book.RVIE;
        }
        throw invalid("No reconocemos si es el registro de compras o el de ventas. Sube el archivo tal como lo descargaste del portal SIRE.");
    }

    private static String field(String[] fields, int position) {
        return position <= fields.length ? fields[position - 1].strip() : "";
    }

    private static long cents(String text, int line) {
        if (text.isEmpty()) {
            return 0;
        }
        var clean = text.replace(",", "");
        if (!AMOUNT.matcher(clean).matches()) {
            throw invalid("La fila %d tiene un monto que no entendemos: %s".formatted(line, abbreviate(text)));
        }
        return new BigDecimal(clean).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static long number(String text, int line) {
        var digits = text.replaceFirst("^0+(?=\\d)", "");
        if (!digits.matches("\\d{1,15}")) {
            throw invalid("La fila %d tiene un número de comprobante que no entendemos: %s".formatted(line, abbreviate(text)));
        }
        return Long.parseLong(digits);
    }

    private static LocalDate day(String text, int line) {
        try {
            return LocalDate.parse(text, DAY);
        } catch (DateTimeParseException exception) {
            throw invalid("La fila %d tiene una fecha que no entendemos: %s".formatted(line, abbreviate(text)));
        }
    }

    private static String abbreviate(String text) {
        return text.length() > 20 ? text.substring(0, 20) + "…" : text;
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.INVALID, "INVALID_SIRE_FILE", message);
    }
}
