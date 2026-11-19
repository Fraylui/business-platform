package com.businessplatform.cash.application.port;

import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.cash.domain.CashModels.CashCountView;
import com.businessplatform.cash.domain.CashModels.CashMode;
import com.businessplatform.cash.domain.CashModels.DayMovement;
import com.businessplatform.cash.domain.CashModels.ManualMovement;
import com.businessplatform.cash.domain.CashModels.MethodTotal;
import com.businessplatform.cash.domain.CashModels.RegisterView;
import com.businessplatform.cash.domain.CashModels.SessionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface CashStore {

    record Session(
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
            String closingNote) {}

    record Closing(UUID sessionId, UUID closedBy, long expectedCents, long countedCents, String note) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Empty when the branch does not exist. A shared lock lets sales run together while the mode stays still. */
    Optional<CashMode> lockModeForSale(UUID businessId, UUID branchId);

    /** An exclusive lock, so the mode cannot change while a sale or a session is starting. */
    Optional<CashMode> lockModeForChange(UUID businessId, UUID branchId);

    Optional<CashMode> mode(UUID businessId, UUID branchId);

    void changeMode(UUID businessId, UUID branchId, CashMode mode);

    boolean hasOpenSessions(UUID businessId, UUID branchId);

    List<RegisterView> registers(UUID businessId, UUID branchId);

    /** Empty when the name is already used in this branch. */
    Optional<UUID> insertRegister(UUID businessId, UUID branchId, String name);

    /** Empty when the register or the person already has an open session. */
    Optional<UUID> openSession(UUID businessId, UUID registerId, UUID branchId, CashMode mode, UUID openedBy, long openingCents);

    Optional<Session> find(UUID businessId, UUID sessionId);

    /** Waits for running sales to finish, so a closing always counts all of them. */
    Optional<Session> lockForClosing(UUID businessId, UUID sessionId);

    /** The session that receives this person's sales, kept in place until the sale ends. */
    Optional<UUID> lockCurrentForSale(UUID businessId, UUID branchId, CashMode mode, UUID personId);

    Optional<UUID> currentSessionId(UUID businessId, UUID branchId, CashMode mode, UUID personId);

    void insertSaleMovement(UUID businessId, LocalDate day, UUID saleId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId);

    void insertManualMovement(
            UUID businessId, LocalDate day, UUID branchId, UUID sessionId, ManualMovement type, long amountCents, String note, UUID actorId);

    void insertDayMovement(UUID businessId, LocalDate day, UUID branchId, DayMovement type, long amountCents, String note, UUID actorId);

    /** Sales of the day that did not go through a register session. */
    List<MethodTotal> daySales(UUID businessId, UUID branchId, LocalDate day);

    /** Debt payments received today outside any register. */
    List<MethodTotal> dayCollections(UUID businessId, UUID branchId, LocalDate day);

    List<MethodTotal> collectionsByMethod(UUID businessId, UUID sessionId);

    /** Cash paid to suppliers today outside any register. */
    long daySupplierPayments(UUID businessId, UUID branchId, LocalDate day);

    long sessionSupplierPayments(UUID businessId, UUID sessionId);

    long dayCommissionPayments(UUID businessId, UUID branchId, LocalDate day);

    long sessionCommissionPayments(UUID businessId, UUID sessionId);

    void insertCommissionPaymentMovement(UUID businessId, LocalDate day, UUID commissionPaymentId, UUID branchId, UUID sessionId, long amountCents, UUID actorId);

    /** Cash given back today outside any register. */
    long dayRefunds(UUID businessId, UUID branchId, LocalDate day);

    long sessionRefunds(UUID businessId, UUID sessionId);

    void insertRefundMovement(UUID businessId, LocalDate day, UUID returnId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId);

    void insertLayawayPaymentMovement(UUID businessId, LocalDate day, UUID paymentId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId);

    void insertLayawayRefundMovement(UUID businessId, LocalDate day, UUID layawayId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId);

    void insertSupplierPaymentMovement(UUID businessId, LocalDate day, UUID purchasePaymentId, UUID branchId, UUID sessionId, long amountCents, UUID actorId);

    void insertCollectionMovement(
            UUID businessId, LocalDate day, UUID creditMovementId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId);

    long dayTotal(UUID businessId, UUID branchId, LocalDate day, DayMovement type);

    void insertCount(UUID businessId, LocalDate day, UUID branchId, long expectedCents, long countedCents, String note, UUID countedBy);

    Optional<CashCountView> lastCount(UUID businessId, UUID branchId, LocalDate day);

    List<MethodTotal> salesByMethod(UUID businessId, UUID sessionId);

    long manualTotal(UUID businessId, UUID sessionId, ManualMovement type);

    void close(UUID businessId, Closing closing);
}
