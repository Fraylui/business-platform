package com.businessplatform.taxmonth.domain;

import com.businessplatform.taxmonth.domain.SireFile.Entry;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * What differs between SUNAT's records and the business's own: receipts only one side has, and receipts whose total
 * is not the same. Receipts match by type, series and number and, for purchases, the supplier's RUC.
 */
public final class SunatComparison {

    /** Totals within ten céntimos are the same receipt rounded differently. */
    static final long TOLERANCE_CENTS = 10;
    /** Each list is cut here: past that, the business has a bigger problem than a list can show. */
    public static final int MAX_LISTED = 200;

    private SunatComparison() {
    }

    /** A receipt as the business recorded it. */
    public record RecordedReceipt(String docType, String series, long number, LocalDate issued, String counterpartDoc, String counterpartName,
                           long taxCents, long totalCents) {}

    public record SunatLine(String docType, String series, long number, LocalDate issued, String counterpartDoc, String counterpartName,
                       long taxCents, long totalCents) {}

    public record SunatDifference(SunatLine sunat, long recordedTotalCents) {}

    public record SunatComparisonResult(int sunatCount, int recordedCount, int matched, long sunatTotalCents, long recordedTotalCents, List<SunatLine> onlyInSunat,
                         int onlyInSunatCount, List<SunatLine> onlyRecorded, int onlyRecordedCount, List<SunatDifference> differentTotals,
                         int otherCurrencyCount) {}

    public static SunatComparisonResult compare(List<Entry> sunat, List<RecordedReceipt> recorded, boolean withCounterpart) {
        var mine = new LinkedHashMap<String, RecordedReceipt>();
        for (var receipt : recorded) {
            mine.put(key(receipt.docType(), receipt.series(), receipt.number(), withCounterpart ? receipt.counterpartDoc() : null), receipt);
        }
        var onlyInSunat = new ArrayList<SunatLine>();
        var differences = new ArrayList<SunatDifference>();
        var matched = 0;
        var otherCurrency = 0;
        long sunatTotal = 0;
        for (var entry : sunat) {
            var line = new SunatLine(entry.docType(), entry.series(), entry.number(), entry.issued(), entry.counterpartDoc(), entry.counterpartName(),
                    entry.taxCents(), entry.totalCents());
            var mineToo = mine.remove(key(entry.docType(), entry.series(), entry.number(), withCounterpart ? entry.counterpartDoc() : null));
            if (!entry.currency().isEmpty() && !"PEN".equals(entry.currency())) {
                otherCurrency++;
                if (mineToo == null) {
                    onlyInSunat.add(line);
                } else {
                    matched++;
                }
                continue;
            }
            sunatTotal += Math.abs(entry.totalCents());
            if (mineToo == null) {
                onlyInSunat.add(line);
            } else {
                matched++;
                if (Math.abs(Math.abs(entry.totalCents()) - Math.abs(mineToo.totalCents())) > TOLERANCE_CENTS) {
                    differences.add(new SunatDifference(line, mineToo.totalCents()));
                }
            }
        }
        var onlyRecorded = mine.values().stream()
                .map(receipt -> new SunatLine(receipt.docType(), receipt.series(), receipt.number(), receipt.issued(), receipt.counterpartDoc(),
                        receipt.counterpartName(), receipt.taxCents(), receipt.totalCents()))
                .sorted(Comparator.comparing(SunatLine::issued).thenComparing(SunatLine::series).thenComparingLong(SunatLine::number))
                .toList();
        onlyInSunat.sort(Comparator.comparing(SunatLine::issued).thenComparing(SunatLine::series).thenComparingLong(SunatLine::number));
        var recordedTotal = recorded.stream().mapToLong(receipt -> Math.abs(receipt.totalCents())).sum();
        return new SunatComparisonResult(sunat.size(), recorded.size(), matched, sunatTotal, recordedTotal, cut(onlyInSunat), onlyInSunat.size(),
                cut(onlyRecorded), onlyRecorded.size(), cut(differences), otherCurrency);
    }

    private static <T> List<T> cut(List<T> list) {
        return List.copyOf(list.size() > MAX_LISTED ? list.subList(0, MAX_LISTED) : list);
    }

    private static String key(String docType, String series, long number, String counterpart) {
        var type = docType.replaceFirst("^0+(?=\\d)", "");
        return type + "|" + series.strip().toUpperCase(Locale.ROOT) + "|" + number + "|" + (counterpart == null ? "" : counterpart.strip());
    }
}
