package com.businessplatform.commission.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Commissions each business sets for the people who attend its customers. */
public final class CommissionModels {

    private CommissionModels() {}

    /** The price a commission comes from: what was charged, after any discount, or the normal price. */
    public enum CommissionBase {
        CHARGED,
        LIST
    }

    /** Whose commission a product is when someone else attended the customer. */
    public enum ProductGoesTo {
        ATTENDANT,
        SELLER
    }

    /** How often the business reviews and pays commissions. */
    public enum CommissionPeriod {
        DAY,
        WEEK,
        FORTNIGHT,
        MONTH
    }

    /** {@code NONE} removes a rule. */
    public enum RuleKind {
        PERCENT,
        FIXED,
        NONE
    }

    public enum PayMethod {
        CASH,
        YAPE,
        PLIN,
        TRANSFER,
        CARD
    }

    public record CommissionSettings(CommissionBase base, ProductGoesTo productGoesTo, boolean recordPayments, CommissionPeriod period) {}

    /** Without a person, the rule applies to everyone who has no rule of their own. */
    public record CommissionRuleChange(UUID personId, RuleKind kind, BigDecimal percent, Long amountCents) {}

    public record CommissionRuleView(UUID personId, String personName, RuleKind kind, BigDecimal percent, Long amountCents) {}

    /** {@code earnedCents} and {@code paidCents} are for the period; {@code owedCents} is everything still unpaid. */
    public record CommissionPersonTotal(UUID personId, String name, long earnedCents, long paidCents, long owedCents, int count) {}

    public record CommissionSummary(LocalDate from, LocalDate to, List<CommissionPersonTotal> people, boolean canManage, boolean recordPayments) {}

    public record CommissionEntryView(
            UUID id,
            UUID saleId,
            String saleCode,
            Instant recordedAt,
            String productName,
            long baseCents,
            RuleKind kind,
            BigDecimal percent,
            long amountCents,
            boolean returned) {}

    public record CommissionPaymentView(UUID id, PayMethod method, long amountCents, Instant paidAt, String paidByName, String note) {}

    public record CommissionPersonDetail(UUID personId, String name, long earnedCents, long paidCents, long owedCents, List<CommissionEntryView> entries, List<CommissionPaymentView> payments) {}

    public record CommissionPayRequest(UUID personId, UUID branchId, PayMethod method, long amountCents, String note) {}
}
