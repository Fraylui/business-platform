package com.businessplatform.customer.application;

import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.SaleCash.CollectionIncome;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.customer.CustomerCredit;
import com.businessplatform.customer.application.port.CustomerStore;
import com.businessplatform.customer.application.port.CustomerStore.NewMovement;
import com.businessplatform.customer.domain.CustomerModels.CreditMovementType;
import com.businessplatform.customer.domain.CustomerModels.CreditMovementView;
import com.businessplatform.customer.domain.CustomerModels.CreditStatement;
import com.businessplatform.customer.domain.CustomerModels.CreditWalletPending;
import com.businessplatform.customer.domain.CustomerModels.PaymentDraft;
import com.businessplatform.customer.domain.CustomerModels.PaymentResult;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** A customer's account is a ledger: credit sales add, payments subtract, and nothing is ever edited. No interest is charged. */
@Service
public class CreditUseCases implements CustomerCredit {

    private static final int STATEMENT_LINES = 200;
    private static final int NOTE_MAX = 200;

    private final CustomerStore store;
    private final SaleCash cash;

    public CreditUseCases(CustomerStore store, SaleCash cash) {
        this.store = store;
        this.cash = cash;
    }

    @Override
    public Optional<Account> lockAccount(UUID businessId, UUID customerId) {
        if (!store.lock(businessId, customerId)) {
            return Optional.empty();
        }
        return store.find(businessId, customerId)
                .map(customer -> new Account(customer.id(), customer.displayName(), customer.balanceCents(), customer.creditLimitCents()));
    }

    @Override
    public void charge(UUID businessId, Charge charge) {
        store.insertMovement(businessId, new NewMovement(
                charge.customerId(), CreditMovementType.CHARGE, charge.amountCents(), charge.saleId(), charge.branchId(), null, null, charge.actorId(), true,
                null, null));
    }

    @Override
    public void creditBack(UUID businessId, CreditBack back) {
        store.insertMovement(businessId, new NewMovement(
                back.customerId(), CreditMovementType.RETURN, back.amountCents(), null, back.branchId(), null, null, back.actorId(), true, null, back.returnId()));
    }

    /** Whoever sells at the branch may receive a payment, and the money enters that branch's register. */
    public PaymentResult pay(AccessContext context, UUID customerId, PaymentDraft payment) {
        if (!context.allows(Permission.SALES_SELL, payment.branchId(), context.personId())) {
            throw DomainException.forbidden();
        }
        var note = payment.note() == null || payment.note().isBlank() ? null : payment.note().strip();
        if (note != null && note.length() > NOTE_MAX) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_NOTE", "La nota puede tener hasta %d letras.".formatted(NOTE_MAX));
        }
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (!store.branchExists(businessId, payment.branchId()) || !store.lock(businessId, customerId)) {
                throw DomainException.notFound();
            }
            var balance = store.balance(businessId, customerId);
            if (payment.amountCents() > balance) {
                throw new DomainException(Kind.UNPROCESSABLE, "PAYMENT_EXCEEDS_DEBT", "El abono no puede ser mayor que la deuda.");
            }
            var wallet = payment.method() == SaleCash.Method.YAPE || payment.method() == SaleCash.Method.PLIN;
            var movementId = store.insertMovement(businessId, new NewMovement(
                    customerId, CreditMovementType.PAYMENT, payment.amountCents(), null, payment.branchId(), payment.method(), note, context.personId(),
                    !wallet || payment.walletConfirmed(), null, null));
            cash.recordCollection(businessId, new CollectionIncome(movementId, payment.branchId(), context.personId(), payment.method(), payment.amountCents()));
            return new PaymentResult(movementId, balance - payment.amountCents());
        });
    }

    public List<CreditWalletPending> walletsPending(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.CASH_VIEW, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        return store.walletsPending(context.businessId(), branchId);
    }

    /**
     * Only someone who can see the money decides whether a wallet payment really arrived. When it did not, a reversal
     * puts the debt back, explained by the note.
     */
    public void reviewWallet(AccessContext context, UUID movementId, boolean received, String note) {
        var cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (!received && cleanNote == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "NOTE_REQUIRED", "Explica qué pasó con este pago.");
        }
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            var payment = store.lockPayment(businessId, movementId).orElseThrow(DomainException::notFound);
            if (!context.allows(Permission.CASH_VIEW, payment.branchId(), context.personId())) {
                throw DomainException.forbidden();
            }
            if (!payment.waiting() || !store.lock(businessId, payment.customerId())
                    || !store.insertWalletReview(businessId, movementId, received, cleanNote, context.personId())) {
                throw new DomainException(Kind.CONFLICT, "WALLET_NOT_PENDING", "Este pago no está pendiente de confirmar.");
            }
            if (!received) {
                store.insertMovement(businessId, new NewMovement(
                        payment.customerId(), CreditMovementType.REVERSAL, payment.amountCents(), null, payment.branchId(), null, cleanNote,
                        context.personId(), true, movementId, null));
            }
            return null;
        });
    }

    public CreditStatement statement(AccessContext context, UUID customerId) {
        if (!(context.has(Permission.SALES_SELL) || context.has(Permission.CREDIT_AUTHORIZE) || context.has(Permission.REPORT_VIEW))) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        store.find(businessId, customerId).orElseThrow(DomainException::notFound);
        var movements = store.movements(businessId, customerId);
        var balance = movements.isEmpty() ? 0 : movements.getLast().balanceAfterCents();
        var newestFirst = movements.reversed().stream().limit(STATEMENT_LINES).toList();
        return new CreditStatement(customerId, balance, owedSince(movements), newestFirst);
    }

    /** Payments cover the oldest credit first, so the first charge they do not fully cover is the debt's age. */
    static Instant owedSince(List<CreditMovementView> oldestFirst) {
        var paid = oldestFirst.stream().mapToLong(item -> switch (item.type()) {
            case PAYMENT, RETURN -> item.amountCents();
            case REVERSAL -> -item.amountCents();
            case CHARGE -> 0;
        }).sum();
        for (var movement : oldestFirst) {
            if (movement.type() != CreditMovementType.CHARGE) {
                continue;
            }
            if (paid < movement.amountCents()) {
                return movement.recordedAt();
            }
            paid -= movement.amountCents();
        }
        return null;
    }
}
