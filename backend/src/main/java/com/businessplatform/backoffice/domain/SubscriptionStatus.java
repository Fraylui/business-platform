package com.businessplatform.backoffice.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Where a business stands with what it pays, worked out from dates instead of stored, so it is never stale. Nothing here
 * suspends anyone: a person running the platform decides that.
 */
public enum SubscriptionStatus {
    TRIAL, ACTIVE, DUE_SOON, GRACE, OVERDUE, SUSPENDED;

    /** Days before the paid date when the business starts being reminded. */
    public static final int DUE_SOON_DAYS = 5;

    public record Terms(int trialDays, int graceDays) {}

    /** {@code paidUntil} is null while the business has never paid. */
    public static SubscriptionStatus of(LocalDate today, LocalDate createdOn, LocalDate paidUntil, boolean held, Terms terms) {
        if (held) {
            return SUSPENDED;
        }
        var covered = paidUntil != null ? paidUntil : trialEnd(createdOn, terms);
        var left = ChronoUnit.DAYS.between(today, covered);
        if (left >= 0) {
            if (paidUntil == null) {
                return TRIAL;
            }
            return left <= DUE_SOON_DAYS ? DUE_SOON : ACTIVE;
        }
        return -left <= terms.graceDays() ? GRACE : OVERDUE;
    }

    public static LocalDate trialEnd(LocalDate createdOn, Terms terms) {
        return createdOn.plusDays(terms.trialDays());
    }

    /** The day a new payment covers to: a month after the later of the paid date and the day it is paid. */
    public static LocalDate nextCover(LocalDate paidOn, LocalDate paidUntil, int months) {
        var from = paidUntil != null && paidUntil.isAfter(paidOn) ? paidUntil : paidOn;
        return from.plusMonths(months);
    }
}
