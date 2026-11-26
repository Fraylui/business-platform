package com.businessplatform.sales.domain;

import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import java.time.LocalDate;

/** When a quote still holds its prices, and which price a sale takes when it comes from one. */
public final class QuoteRules {

    public static final int DEFAULT_VALID_DAYS = 7;
    public static final int MIN_VALID_DAYS = 1;
    public static final int MAX_VALID_DAYS = 90;

    private QuoteRules() {}

    /** An open quote is still valid on its last day. */
    public static QuoteStatus status(String stored, LocalDate validUntil, LocalDate today) {
        var status = QuoteStatus.valueOf(stored);
        return status == QuoteStatus.OPEN && validUntil.isBefore(today) ? QuoteStatus.EXPIRED : status;
    }

    /** A valid quote keeps its price unless today's is lower; an expired one takes today's. */
    public static long priceOnConversion(long quotedCents, long todayCents, boolean expired) {
        return expired ? todayCents : Math.min(quotedCents, todayCents);
    }

    public static String code(long number) {
        return "P-%06d".formatted(number);
    }
}
