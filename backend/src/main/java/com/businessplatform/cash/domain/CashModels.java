package com.businessplatform.cash.domain;

import com.businessplatform.cash.SaleCash.Method;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The vocabulary of money control. Amounts are always in cents. */
public final class CashModels {

    private CashModels() {}

    public enum CashMode {
        INCOME_ONLY,
        SHARED,
        PER_USER,
        MULTIPLE
    }

    public enum SessionStatus {
        OPEN,
        CLOSED
    }

    public enum ManualMovement {
        CASH_IN,
        CASH_OUT
    }

    /** Money noted by branches that control their income without opening a register. */
    public enum DayMovement {
        FLOAT,
        EXPENSE
    }

    public record CashCountView(
            UUID id, Instant countedAt, String countedByName, long expectedCents, long countedCents, long differenceCents, String note) {}

    /** Totals stay hidden from people without permission to view the money. */
    public record CashDay(
            LocalDate day,
            CashMode mode,
            Long floatCents,
            List<MethodTotal> salesByMethod,
            Long expensesCents,
            Long expectedCashCents,
            CashCountView lastCount,
            List<MethodTotal> collectionsByMethod,
            Long supplierPaymentsCents,
            Long refundsCents,
            Long commissionPaymentsCents) {}

    public record RegisterView(UUID id, String name, boolean isDefault, UUID openSessionId, String openedByName) {}

    public record MethodTotal(Method method, long amountCents) {}

    /** The expected amount stays hidden from people who count the money without permission to view it. */
    public record SessionView(
            UUID id,
            UUID registerId,
            String registerName,
            UUID branchId,
            CashMode mode,
            SessionStatus status,
            UUID openedBy,
            String openedByName,
            Instant openedAt,
            long openingCents,
            Instant closedAt,
            String closedByName,
            Long expectedCents,
            Long countedCents,
            Long differenceCents,
            String closingNote,
            List<MethodTotal> salesByMethod,
            Long cashInCents,
            Long cashOutCents,
            List<MethodTotal> collectionsByMethod,
            Long supplierPaymentsCents,
            Long refundsCents,
            Long commissionPaymentsCents) {}

    public record CashStatus(CashMode mode, boolean sessionRequired, List<RegisterView> registers, SessionView currentSession) {}
}
