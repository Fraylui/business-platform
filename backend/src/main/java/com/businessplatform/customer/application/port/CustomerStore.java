package com.businessplatform.customer.application.port;

import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.customer.domain.CustomerModels.CreditMovementType;
import com.businessplatform.customer.domain.CustomerModels.CreditMovementView;
import com.businessplatform.customer.domain.CustomerModels.CreditWalletPending;
import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerRequirements;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface CustomerStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Empty when another customer already has that document. */
    Optional<UUID> insert(UUID businessId, CustomerDraft draft, UUID createdBy);

    /** False when another customer already has that document. */
    boolean update(UUID businessId, UUID customerId, CustomerDraft draft);

    /** Holds the customer until the transaction ends, so two changes or two credits never cross. */
    boolean lock(UUID businessId, UUID customerId);

    Optional<CustomerDetail> find(UUID businessId, UUID customerId);

    /** Every word must appear in a name, the phone or the document, without accents or capital letters. */
    /** Customers matching the text; only those who owe when asked, ordered by name or by the largest debt. */
    List<CustomerSummary> search(UUID businessId, String text, boolean owing, boolean largestDebtFirst, UUID customerTypeId, int limit);

    boolean branchExists(UUID businessId, UUID branchId);

    /** The sum of the whole account: charges add, payments subtract. */
    long balance(UUID businessId, UUID customerId);

    record NewMovement(
            UUID customerId,
            CreditMovementType type,
            long amountCents,
            UUID saleId,
            UUID branchId,
            Method method,
            String note,
            UUID recordedBy,
            boolean walletConfirmed,
            UUID reversesId,
            UUID saleReturnId) {}

    /** A payment waiting for review, held until the review ends. */
    record WaitingPayment(UUID movementId, UUID customerId, UUID branchId, long amountCents, boolean waiting) {}

    Optional<WaitingPayment> lockPayment(UUID businessId, UUID movementId);

    /** False when the payment was already reviewed. */
    boolean insertWalletReview(UUID businessId, UUID movementId, boolean received, String note, UUID reviewedBy);

    List<CreditWalletPending> walletsPending(UUID businessId, UUID branchId);

    UUID insertMovement(UUID businessId, NewMovement movement);

    /** The whole account, oldest first. */
    List<CreditMovementView> movements(UUID businessId, UUID customerId);

    void recordEvent(UUID businessId, UUID actorId, String action, UUID customerId);

    CustomerRequirements requirements(UUID businessId);

    void saveRequirements(UUID businessId, CustomerRequirements requirements, UUID actorId);
}
