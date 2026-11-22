package com.businessplatform.einvoice.domain;

/** Writes an amount in soles the way a Peruvian receipt states it: "SON CIENTO VEINTE CON 50/100 SOLES". */
public final class AmountInWords {

    private static final String[] UNITS = {"", "UNO", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO", "NUEVE",
            "DIEZ", "ONCE", "DOCE", "TRECE", "CATORCE", "QUINCE", "DIECISEIS", "DIECISIETE", "DIECIOCHO", "DIECINUEVE",
            "VEINTE", "VEINTIUNO", "VEINTIDOS", "VEINTITRES", "VEINTICUATRO", "VEINTICINCO", "VEINTISEIS", "VEINTISIETE",
            "VEINTIOCHO", "VEINTINUEVE"};
    private static final String[] TENS = {"", "", "", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA", "SETENTA", "OCHENTA", "NOVENTA"};
    private static final String[] HUNDREDS = {"", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS", "QUINIENTOS",
            "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS"};

    private AmountInWords() {
    }

    public static String soles(long cents) {
        if (cents < 0) {
            throw new IllegalArgumentException("An amount to pay is never negative");
        }
        var whole = cents / 100;
        var words = whole == 0 ? "CERO" : number(whole);
        return "SON " + words + " CON " + (cents % 100 < 10 ? "0" : "") + cents % 100 + "/100 SOLES";
    }

    private static String number(long n) {
        if (n >= 1_000_000) {
            var millions = n / 1_000_000;
            var head = millions == 1 ? "UN MILLON" : apocope(number(millions)) + " MILLONES";
            return n % 1_000_000 == 0 ? head : head + " " + number(n % 1_000_000);
        }
        if (n >= 1_000) {
            var thousands = n / 1_000;
            var head = thousands == 1 ? "MIL" : apocope(number(thousands)) + " MIL";
            return n % 1_000 == 0 ? head : head + " " + number(n % 1_000);
        }
        if (n == 100) {
            return "CIEN";
        }
        if (n > 100) {
            return n % 100 == 0 ? HUNDREDS[(int) (n / 100)] : HUNDREDS[(int) (n / 100)] + " " + number(n % 100);
        }
        if (n < 30) {
            return UNITS[(int) n];
        }
        return n % 10 == 0 ? TENS[(int) (n / 10)] : TENS[(int) (n / 10)] + " Y " + UNITS[(int) (n % 10)];
    }

    /** "Veintiuno mil" is said "veintiun mil", and "uno millones" never happens. */
    private static String apocope(String words) {
        if (words.endsWith("VEINTIUNO")) {
            return words.substring(0, words.length() - 3) + "UN";
        }
        return words.endsWith("UNO") ? words.substring(0, words.length() - 1) : words;
    }
}
