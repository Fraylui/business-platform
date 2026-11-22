package com.businessplatform.inventory.domain;

/** EAN-13 codes for goods that came without one, inside GS1's in-store range (prefix 20), so they never clash with a factory code. */
public final class InternalBarcode {

    private InternalBarcode() {
    }

    /** The code for the n-th label of a business: 20, ten digits and the check digit. */
    public static String ean13(long number) {
        if (number < 1 || number > 9_999_999_999L) {
            throw new IllegalArgumentException("number out of range");
        }
        var body = "20" + String.format("%010d", number);
        return body + checkDigit(body);
    }

    /** The GS1 check digit: odd positions from the right weigh 3, the rest weigh 1. */
    static int checkDigit(String twelveDigits) {
        var sum = 0;
        for (var index = 0; index < twelveDigits.length(); index++) {
            var digit = twelveDigits.charAt(twelveDigits.length() - 1 - index) - '0';
            sum += index % 2 == 0 ? digit * 3 : digit;
        }
        return (10 - sum % 10) % 10;
    }
}
