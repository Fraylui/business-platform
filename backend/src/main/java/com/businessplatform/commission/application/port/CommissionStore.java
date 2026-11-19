package com.businessplatform.commission.application.port;

import com.businessplatform.commission.domain.CommissionModels.CommissionSettings;
import com.businessplatform.commission.domain.CommissionModels.CommissionEntryView;
import com.businessplatform.commission.domain.CommissionModels.PayMethod;
import com.businessplatform.commission.domain.CommissionModels.CommissionPaymentView;
import com.businessplatform.commission.domain.CommissionModels.CommissionPersonTotal;
import com.businessplatform.commission.domain.CommissionModels.RuleKind;
import com.businessplatform.commission.domain.CommissionModels.CommissionRuleView;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

public interface CommissionStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean enabled(UUID businessId);

    CommissionSettings settings(UUID businessId);

    void saveSettings(UUID businessId, CommissionSettings settings);

    boolean productExists(UUID businessId, UUID productId);

    boolean isService(UUID businessId, UUID productId);

    boolean activeStaff(UUID businessId, UUID personId);

    Optional<String> staffName(UUID businessId, UUID personId);

    void insertRule(UUID businessId, UUID productId, UUID personId, RuleKind kind, Integer basisPoints, Long amountCents, UUID setBy);

    /** The rules in force for a product, the general one first. */
    List<CommissionRuleView> rules(UUID businessId, UUID productId);

    record ActiveRule(RuleKind kind, Integer basisPoints, Long amountCents) {}

    /** The person's own rule, or else the general one; empty when neither is in force. */
    Optional<ActiveRule> ruleFor(UUID businessId, UUID productId, UUID personId);

    record NewEntry(UUID saleLineId, UUID returnId, UUID personId, UUID branchId, long baseCents, RuleKind kind, Integer basisPoints, long amountCents) {}

    void insertEntry(UUID businessId, NewEntry entry);

    /** What a sale line earned and how much of it returns already took back. */
    record Earned(UUID personId, UUID branchId, long baseCents, RuleKind kind, Integer basisPoints, long amountCents, long takenBackCents) {}

    Optional<Earned> earnedBy(UUID businessId, UUID saleLineId);

    /**
     * Totals per person for the period. {@code branches} limits them to those branches when not null; {@code person}
     * limits them to one person when not null.
     */
    List<CommissionPersonTotal> totals(UUID businessId, LocalDate from, LocalDate to, Set<UUID> branches, UUID person);

    List<CommissionEntryView> entries(UUID businessId, UUID personId, LocalDate from, LocalDate to, Set<UUID> branches);

    List<CommissionPaymentView> payments(UUID businessId, UUID personId, LocalDate from, LocalDate to, Set<UUID> branches);

    /** Locks the person's account until the transaction ends, so two payments never pay the same debt. */
    long lockOwed(UUID businessId, UUID personId);

    long owed(UUID businessId, UUID personId);

    void insertPayment(UUID businessId, UUID paymentId, UUID personId, UUID branchId, PayMethod method, long amountCents, String note, UUID paidBy);

    boolean branchExists(UUID businessId, UUID branchId);
}
