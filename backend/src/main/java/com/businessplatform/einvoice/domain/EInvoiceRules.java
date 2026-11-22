package com.businessplatform.einvoice.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.einvoice.domain.EInvoiceModels.Buyer;
import com.businessplatform.einvoice.domain.EInvoiceModels.DocumentType;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineAmounts;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineInput;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.SunatOutcome;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** The rules every electronic receipt follows before it is written, and how the tax office's answers are read. */
public final class EInvoiceRules {

    /** A receipt above S/ 700 must name its buyer. */
    public static final long ANONYMOUS_LIMIT_CENTS = 70_000;
    public static final int MAX_LINES = 500;

    private static final int[] RUC_WEIGHTS = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
    private static final Pattern RUC = Pattern.compile("(10|15|16|17|20)\\d{9}");
    private static final Pattern DNI = Pattern.compile("\\d{8}");
    private static final Pattern SERIES_TAIL = Pattern.compile("[A-Z0-9]{3}");

    private EInvoiceRules() {
    }

    public static boolean isValidRuc(String ruc) {
        if (ruc == null || !RUC.matcher(ruc).matches()) {
            return false;
        }
        var sum = 0;
        for (var i = 0; i < RUC_WEIGHTS.length; i++) {
            sum += (ruc.charAt(i) - '0') * RUC_WEIGHTS[i];
        }
        var check = 11 - sum % 11;
        var expected = check == 10 ? 0 : check == 11 ? 1 : check;
        return ruc.charAt(10) - '0' == expected;
    }

    public static boolean isValidDni(String dni) {
        return dni != null && DNI.matcher(dni).matches();
    }

    /**
     * Takes the tax out of prices that include it, line by line, the way the tax office checks it: the value is
     * rounded half up and the tax is what remains, so every line adds up to exactly what the buyer pays.
     */
    public static EInvoiceModels.Totals totals(List<LineInput> inputs) {
        if (inputs == null || inputs.isEmpty() || inputs.size() > MAX_LINES) {
            throw invalid("INVALID_RECEIPT_LINES", "El comprobante debe tener entre 1 y " + MAX_LINES + " productos.");
        }
        var lines = new ArrayList<LineAmounts>(inputs.size());
        long taxed = 0;
        long exempt = 0;
        long unaffected = 0;
        long tax = 0;
        long bagTax = 0;
        var rate = 0;
        for (var input : inputs) {
            if (input.quantityThousandths() <= 0 || input.unitPriceCents() < 0 || input.totalCents() < 0) {
                throw invalid("INVALID_RECEIPT_LINES", "Cada producto debe tener una cantidad y un precio válidos.");
            }
            var taxable = input.treatment() == TaxTreatment.TAXED;
            if (taxable ? input.taxRateBasisPoints() <= 0 || input.taxRateBasisPoints() > 10_000 : input.taxRateBasisPoints() != 0) {
                throw invalid("INVALID_TAX_RATE", "La tasa de IGV del producto no corresponde a su tipo.");
            }
            if (taxable) {
                if (rate != 0 && rate != input.taxRateBasisPoints()) {
                    throw invalid("MIXED_TAX_RATES", "Un comprobante no puede mezclar tasas de IGV. Emite uno por cada tasa.");
                }
                rate = input.taxRateBasisPoints();
            }
            // The bag tax is a fixed amount per bag, taken first from the price; the rest carries the IGV.
            var lineBagTax = 0L;
            if (input.bagTaxPerUnitCents() > 0) {
                if (input.quantityThousandths() % 1_000 != 0) {
                    throw invalid("BAGS_ARE_WHOLE", "Las bolsas se venden por unidad.");
                }
                lineBagTax = input.quantityThousandths() / 1_000 * input.bagTaxPerUnitCents();
                if (input.totalCents() <= lineBagTax) {
                    throw invalid("BAG_PRICE_TOO_LOW", "El precio de la bolsa debe ser mayor que el impuesto a las bolsas.");
                }
            }
            var total = input.totalCents() - lineBagTax;
            var value = taxable ? divideHalfUp(Math.multiplyExact(total, 10_000L), 10_000L + input.taxRateBasisPoints()) : total;
            var lineTax = total - value;
            bagTax += lineBagTax;
            lines.add(new LineAmounts(input.quantityThousandths(), input.unitPriceCents(), input.treatment(), input.taxRateBasisPoints(), value, lineTax,
                    input.totalCents(), lineBagTax, input.bagTaxPerUnitCents()));
            switch (input.treatment()) {
                case TAXED -> taxed += value;
                case EXEMPT -> exempt += value;
                case UNAFFECTED -> unaffected += value;
            }
            tax += lineTax;
        }
        return new EInvoiceModels.Totals(List.copyOf(lines), taxed, exempt, unaffected, tax, taxed + exempt + unaffected + tax + bagTax, bagTax, rate);
    }

    /**
     * The IGV rate (IGV plus municipal promotion tax) on a day. The reduced MYPE rate for restaurants and hotels
     * (Ley 31556 and its extension) is 10.5 % in 2026 and 15 % in 2027, then ends. To be confirmed with an accountant;
     * a change of law changes this table only.
     */
    public static int igvRate(EInvoiceModels.IgvPlan plan, LocalDate day) {
        if (plan == EInvoiceModels.IgvPlan.MYPE_REDUCED) {
            if (day.getYear() == 2026) {
                return 1_050;
            }
            if (day.getYear() == 2027) {
                return 1_500;
            }
        }
        return 1_800;
    }

    /** The tax on each plastic bag (ICBPER): S/ 0.50 from 2023 on (Ley 30884). */
    public static long bagTaxPerUnitCents(LocalDate day) {
        return day.getYear() >= 2023 ? 50 : 30;
    }

    public static void checkBuyer(ReceiptKind kind, Buyer buyer, long payableCents) {
        if (buyer == null) {
            throw invalid("BUYER_REQUIRED", "Indica a quién se emite el comprobante.");
        }
        switch (buyer.documentType()) {
            case RUC -> {
                if (!isValidRuc(buyer.documentNumber())) {
                    throw invalid("INVALID_RUC", "El RUC no es válido. Revisa los 11 números.");
                }
            }
            case DNI -> {
                if (!isValidDni(buyer.documentNumber())) {
                    throw invalid("INVALID_DNI", "El DNI debe tener 8 números.");
                }
            }
            case FOREIGNER_CARD, PASSPORT -> {
                if (buyer.documentNumber() == null || !buyer.documentNumber().matches("[A-Za-z0-9]{4,15}")) {
                    throw invalid("INVALID_DOCUMENT", "El número de documento no es válido.");
                }
            }
            case NONE -> {
            }
        }
        var named = buyer.documentType() != DocumentType.NONE;
        if (named && (buyer.name() == null || buyer.name().isBlank() || buyer.name().length() > 200)) {
            throw invalid("BUYER_NAME_REQUIRED", "Escribe el nombre o la razón social del cliente.");
        }
        if (kind == ReceiptKind.INVOICE && buyer.documentType() != DocumentType.RUC) {
            throw invalid("INVOICE_NEEDS_RUC", "Para emitir una factura, el cliente debe tener RUC.");
        }
        if (kind == ReceiptKind.RECEIPT && !named && payableCents > ANONYMOUS_LIMIT_CENTS) {
            throw invalid("RECEIPT_NEEDS_BUYER", "Una boleta de más de S/ 700 debe llevar el DNI o el documento del cliente.");
        }
    }

    /** Receipts start with B and invoices with F; a credit note takes the letter of what it corrects. */
    public static void checkSeries(ReceiptKind kind, String series) {
        var ok = series != null && series.length() == 4 && SERIES_TAIL.matcher(series.substring(1)).matches()
                && (kind == ReceiptKind.CREDIT_NOTE ? series.charAt(0) == 'B' || series.charAt(0) == 'F' : series.charAt(0) == kind.letter());
        if (!ok) {
            var letter = kind == ReceiptKind.CREDIT_NOTE ? "B o F" : String.valueOf(kind.letter());
            throw invalid("INVALID_SERIES", "La serie debe tener 4 caracteres en mayúscula y empezar con " + letter + ".");
        }
    }

    public static boolean creditNoteSeriesMatches(String noteSeries, String correctedSeries) {
        return noteSeries.charAt(0) == correctedSeries.charAt(0);
    }

    /**
     * Reads a response code: 0 accepted, 4000 and above accepted with remarks, 2000 to 3999 rejected for good, 1033
     * already registered, and anything else (exceptions 0100 to 1999, SOAP faults) means nothing was decided yet.
     */
    public static SunatOutcome outcome(String code) {
        if (code == null || !code.matches("\\d{1,4}")) {
            return SunatOutcome.RETRY;
        }
        var number = Integer.parseInt(code);
        if (number == 0) {
            return SunatOutcome.ACCEPTED;
        }
        if (number == 1033) {
            return SunatOutcome.ALREADY_RECEIVED;
        }
        if (number >= 4000) {
            return SunatOutcome.OBSERVED;
        }
        if (number >= 2000) {
            return SunatOutcome.REJECTED;
        }
        return SunatOutcome.RETRY;
    }

    /** The text inside the printed receipt's QR, in the order the tax office's reader expects. */
    public static String qrText(String issuerRuc, ReceiptKind kind, String series, long number, long taxCents, long payableCents,
                                LocalDate issued, Buyer buyer, String digest) {
        return String.join("|", issuerRuc, kind.code(), series, Long.toString(number), amount(taxCents), amount(payableCents),
                issued.toString(), buyer.documentType().code(), buyer.documentNumber(), digest) + "|";
    }

    /** Cents written as the tax office writes amounts: two decimals and a point. */
    public static String amount(long cents) {
        var sign = cents < 0 ? "-" : "";
        var abs = Math.abs(cents);
        return sign + abs / 100 + "." + (abs % 100 < 10 ? "0" : "") + abs % 100;
    }

    private static long divideHalfUp(long dividend, long divisor) {
        return Math.floorDiv(dividend * 2 + divisor, divisor * 2);
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
