package com.businessplatform.cash.application;

import com.businessplatform.cash.OpenOrders;
import com.businessplatform.cash.SaleCash;
import com.businessplatform.cash.application.port.CashStore;
import com.businessplatform.cash.application.port.CashStore.Closing;
import com.businessplatform.cash.application.port.CashStore.Session;
import com.businessplatform.cash.domain.CashModels.CashCountView;
import com.businessplatform.cash.domain.CashModels.CashDay;
import com.businessplatform.cash.domain.CashModels.CashMode;
import com.businessplatform.cash.domain.CashModels.CashStatus;
import com.businessplatform.cash.domain.CashModels.DayMovement;
import com.businessplatform.cash.domain.CashModels.ManualMovement;
import com.businessplatform.cash.domain.CashModels.MethodTotal;
import com.businessplatform.cash.domain.CashModels.RegisterView;
import com.businessplatform.cash.domain.CashModels.SessionStatus;
import com.businessplatform.cash.domain.CashModels.SessionView;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Keeps every sol accounted for, whichever way the branch chooses to control its money. */
@Service
public class CashUseCases implements SaleCash {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private final CashStore store;
    private final Clock clock;
    private final BusinessEvents events;
    private final OpenOrders openOrders;

    public CashUseCases(CashStore store, Clock clock, BusinessEvents events, OpenOrders openOrders) {
        this.store = store;
        this.clock = clock;
        this.events = events;
        this.openOrders = openOrders;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    @Override
    public void recordSale(UUID businessId, SaleIncome income) {
        if (income.soldOn() != null) {
            var sessionId = income.soldOn().equals(today()) ? sessionIfOpen(businessId, income.branchId(), income.sellerId()) : null;
            store.insertSaleMovement(businessId, income.soldOn(), income.saleId(), income.branchId(), sessionId, income.method(), income.amountCents(), income.sellerId());
            return;
        }
        var sessionId = sessionReceiving(businessId, income.branchId(), income.sellerId());
        store.insertSaleMovement(businessId, today(), income.saleId(), income.branchId(), sessionId, income.method(), income.amountCents(), income.sellerId());
    }

    @Override
    public void recordCollection(UUID businessId, CollectionIncome income) {
        var sessionId = sessionReceiving(businessId, income.branchId(), income.receiverId());
        store.insertCollectionMovement(
                businessId, today(), income.creditMovementId(), income.branchId(), sessionId, income.method(), income.amountCents(), income.receiverId());
    }

    @Override
    public void recordSupplierPayment(UUID businessId, SupplierPayment payment) {
        var sessionId = sessionReceiving(businessId, payment.branchId(), payment.payerId());
        if (sessionId != null) {
            var session = store.find(businessId, sessionId).orElseThrow(DomainException::notFound);
            if (payment.amountCents() > expectedCash(businessId, session)) {
                throw new DomainException(Kind.CONFLICT, "NOT_ENOUGH_CASH", "No hay suficiente efectivo en la caja para este pago.");
            }
        }
        store.insertSupplierPaymentMovement(
                businessId, today(), payment.purchasePaymentId(), payment.branchId(), sessionId, payment.amountCents(), payment.payerId());
    }

    @Override
    public void recordCommissionPayment(UUID businessId, CommissionPayment payment) {
        var sessionId = refundSession(businessId, payment.branchId(), payment.payerId(), Method.CASH, payment.amountCents());
        store.insertCommissionPaymentMovement(businessId, today(), payment.commissionPaymentId(), payment.branchId(), sessionId, payment.amountCents(), payment.payerId());
    }

    @Override
    public void recordRefund(UUID businessId, Refund refund) {
        var sessionId = refundSession(businessId, refund.branchId(), refund.actorId(), refund.method(), refund.amountCents());
        store.insertRefundMovement(businessId, today(), refund.returnId(), refund.branchId(), sessionId, refund.method(), refund.amountCents(), refund.actorId());
    }

    @Override
    public void recordLayawayPayment(UUID businessId, LayawayIncome income) {
        var sessionId = sessionReceiving(businessId, income.branchId(), income.receiverId());
        store.insertLayawayPaymentMovement(businessId, today(), income.paymentId(), income.branchId(), sessionId, income.method(), income.amountCents(), income.receiverId());
    }

    @Override
    public void recordLayawayRefund(UUID businessId, LayawayRefund refund) {
        var sessionId = refundSession(businessId, refund.branchId(), refund.actorId(), refund.method(), refund.amountCents());
        store.insertLayawayRefundMovement(businessId, today(), refund.layawayId(), refund.branchId(), sessionId, refund.method(), refund.amountCents(), refund.actorId());
    }

    /** Cash given back needs the person's open register when the branch works with one, and never more than it holds. */
    private UUID refundSession(UUID businessId, UUID branchId, UUID actorId, Method method, long amountCents) {
        var sessionId = sessionReceiving(businessId, branchId, actorId);
        if (method == Method.CASH) {
            var available = sessionId == null
                    ? expectedToday(businessId, branchId, today())
                    : expectedCash(businessId, store.find(businessId, sessionId).orElseThrow(DomainException::notFound));
            if (amountCents > available) {
                throw new DomainException(Kind.CONFLICT, "NOT_ENOUGH_CASH", "No hay suficiente efectivo en la caja para devolver.");
            }
        }
        return sessionId;
    }

    /** Null in branches that only track income. Otherwise the register the person works must be open. */
    /** A sale already made cannot wait for a register to open: with none open, its money waits to be settled. */
    private UUID sessionIfOpen(UUID businessId, UUID branchId, UUID personId) {
        var mode = store.lockModeForSale(businessId, branchId).orElseThrow(DomainException::notFound);
        return mode == CashMode.INCOME_ONLY ? null : store.lockCurrentForSale(businessId, branchId, mode, personId).orElse(null);
    }

    private UUID sessionReceiving(UUID businessId, UUID branchId, UUID personId) {
        var mode = store.lockModeForSale(businessId, branchId).orElseThrow(DomainException::notFound);
        if (mode == CashMode.INCOME_ONLY) {
            return null;
        }
        return store.lockCurrentForSale(businessId, branchId, mode, personId)
                .orElseThrow(() -> new DomainException(Kind.CONFLICT, "CASH_SESSION_REQUIRED", "Abre la caja antes de cobrar."));
    }

    /** Today's money for branches that do not open a register. */
    public CashDay day(AccessContext context, UUID branchId) {
        requireBranchAccess(context, branchId);
        var businessId = context.businessId();
        var mode = store.mode(businessId, branchId).orElseThrow(DomainException::notFound);
        var day = today();
        if (!context.allows(Permission.CASH_VIEW, branchId, context.personId())) {
            return new CashDay(day, mode, null, List.of(), null, null, null, List.of(), null, null, null);
        }
        return new CashDay(
                day, mode, store.dayTotal(businessId, branchId, day, DayMovement.FLOAT), store.daySales(businessId, branchId, day),
                store.dayTotal(businessId, branchId, day, DayMovement.EXPENSE), expectedToday(businessId, branchId, day),
                store.lastCount(businessId, branchId, day).orElse(null), store.dayCollections(businessId, branchId, day),
                store.daySupplierPayments(businessId, branchId, day), store.dayRefunds(businessId, branchId, day),
                store.dayCommissionPayments(businessId, branchId, day));
    }

    public void recordDayMovement(AccessContext context, UUID branchId, DayMovement type, long amountCents, String note) {
        var cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (type == DayMovement.EXPENSE && cleanNote == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "NOTE_REQUIRED", "Escribe en qué se gastó.");
        }
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            requireSimpleMode(context, branchId);
            store.insertDayMovement(businessId, today(), branchId, type, amountCents, cleanNote, context.personId());
            return null;
        });
    }

    /** Counting is optional and never stops a sale. It only tells how far the drawer is from the expected cash. */
    public CashCountView countDay(AccessContext context, UUID branchId, long countedCents, String note) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            requireSimpleMode(context, branchId);
            var day = today();
            var cleanNote = note == null || note.isBlank() ? null : note.strip();
            store.insertCount(businessId, day, branchId, expectedToday(businessId, branchId, day), countedCents, cleanNote, context.personId());
            return store.lastCount(businessId, branchId, day).orElseThrow(DomainException::notFound);
        });
    }

    private void requireSimpleMode(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.CASH_OPERATE, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var mode = store.lockModeForSale(context.businessId(), branchId).orElseThrow(DomainException::notFound);
        if (mode != CashMode.INCOME_ONLY) {
            throw new DomainException(Kind.CONFLICT, "CASH_REGISTER_IN_USE", "Esta sucursal registra su dinero desde la caja abierta.");
        }
    }

    private long expectedToday(UUID businessId, UUID branchId, LocalDate day) {
        var cashIn = cashOf(store.daySales(businessId, branchId, day)) + cashOf(store.dayCollections(businessId, branchId, day));
        return store.dayTotal(businessId, branchId, day, DayMovement.FLOAT) + cashIn - store.dayTotal(businessId, branchId, day, DayMovement.EXPENSE)
                - store.daySupplierPayments(businessId, branchId, day) - store.dayRefunds(businessId, branchId, day)
                - store.dayCommissionPayments(businessId, branchId, day);
    }

    private static long cashOf(List<MethodTotal> totals) {
        return totals.stream().filter(total -> total.method() == Method.CASH).mapToLong(MethodTotal::amountCents).sum();
    }

    public CashStatus status(AccessContext context, UUID branchId) {
        requireBranchAccess(context, branchId);
        var businessId = context.businessId();
        var mode = store.mode(businessId, branchId).orElseThrow(DomainException::notFound);
        var current = mode == CashMode.INCOME_ONLY
                ? null
                : store.currentSessionId(businessId, branchId, mode, context.personId())
                        .flatMap(id -> store.find(businessId, id))
                        .map(session -> toView(context, session))
                        .orElse(null);
        return new CashStatus(mode, mode != CashMode.INCOME_ONLY, store.registers(businessId, branchId), current);
    }

    /** Sessions must be closed first, so no money is left without someone responsible for it. */
    public void changeMode(AccessContext context, UUID branchId, CashMode mode) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            store.lockModeForChange(businessId, branchId).orElseThrow(DomainException::notFound);
            if (store.hasOpenSessions(businessId, branchId)) {
                throw new DomainException(Kind.CONFLICT, "CASH_SESSIONS_OPEN", "Cierra las cajas abiertas antes de cambiar el modo.");
            }
            store.changeMode(businessId, branchId, mode);
            return null;
        });
    }

    public RegisterView createRegister(AccessContext context, UUID branchId, String name) {
        var businessId = context.businessId();
        store.mode(businessId, branchId).orElseThrow(DomainException::notFound);
        var id = store.insertRegister(businessId, branchId, name.strip())
                .orElseThrow(() -> new DomainException(Kind.CONFLICT, "REGISTER_NAME_TAKEN", "Ya existe una caja con ese nombre."));
        return new RegisterView(id, name.strip(), false, null, null);
    }

    public SessionView open(AccessContext context, UUID branchId, UUID requestedRegisterId, long openingCents) {
        if (!context.allows(Permission.CASH_OPERATE, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var mode = store.lockModeForSale(businessId, branchId).orElseThrow(DomainException::notFound);
            if (mode == CashMode.INCOME_ONLY) {
                throw new DomainException(Kind.CONFLICT, "CASH_SESSIONS_NOT_USED", "Esta sucursal solo controla ingresos y no necesita abrir caja.");
            }
            var registerId = registerToOpen(store.registers(businessId, branchId), mode, requestedRegisterId);
            var sessionId = store.openSession(businessId, registerId, branchId, mode, context.personId(), openingCents)
                    .orElseThrow(() -> new DomainException(Kind.CONFLICT, "CASH_SESSION_ALREADY_OPEN", "Esta caja ya está abierta."));
            return toView(context, store.find(businessId, sessionId).orElseThrow(DomainException::notFound));
        });
    }

    public SessionView detail(AccessContext context, UUID sessionId) {
        var session = store.find(context.businessId(), sessionId).orElseThrow(DomainException::notFound);
        var visible = context.allows(Permission.CASH_VIEW, session.branchId(), session.openedBy()) || mayOperate(context, session);
        if (!visible) {
            throw DomainException.notFound();
        }
        return toView(context, session);
    }

    public SessionView recordManual(AccessContext context, UUID sessionId, ManualMovement type, long amountCents, String note) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var session = lockOpenSession(context, sessionId);
            if (type == ManualMovement.CASH_OUT && amountCents > expectedCash(businessId, session)) {
                throw new DomainException(Kind.CONFLICT, "NOT_ENOUGH_CASH", "No hay suficiente efectivo en la caja para este retiro.");
            }
            store.insertManualMovement(businessId, today(), session.branchId(), sessionId, type, amountCents, note.strip(), context.personId());
            return toView(context, session);
        });
    }

    /** The difference is saved exactly as counted. A missing amount must always be explained. */
    public SessionView close(AccessContext context, UUID sessionId, long countedCents, String note) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var session = lockOpenSession(context, sessionId);
            if (openOrders.blockClosing(businessId, session.branchId())) {
                throw new DomainException(Kind.CONFLICT, "OPEN_ORDERS", "Quedan cuentas abiertas en la sucursal. Cóbralas antes de cerrar la caja.");
            }
            var expected = expectedCash(businessId, session);
            var cleanNote = note == null || note.isBlank() ? null : note.strip();
            if (countedCents != expected && cleanNote == null) {
                throw new DomainException(Kind.UNPROCESSABLE, "CLOSING_NOTE_REQUIRED", "Explica por qué el dinero contado no coincide.");
            }
            store.close(businessId, new Closing(sessionId, context.personId(), expected, countedCents, cleanNote));
            events.publish(businessId, new NewEvent(
                    "cash.closed", "cash-session", sessionId, context.personId(), session.branchId(),
                    Map.of("expectedCents", expected, "countedCents", countedCents, "differenceCents", countedCents - expected)));
            return toClosedView(context, store.find(businessId, sessionId).orElseThrow(DomainException::notFound));
        });
    }

    private Session lockOpenSession(AccessContext context, UUID sessionId) {
        var session = store.lockForClosing(context.businessId(), sessionId).orElseThrow(DomainException::notFound);
        if (!mayOperate(context, session)) {
            throw DomainException.forbidden();
        }
        if (session.status() != SessionStatus.OPEN) {
            throw new DomainException(Kind.CONFLICT, "CASH_SESSION_CLOSED", "Esta caja ya está cerrada.");
        }
        return session;
    }

    /** Anyone in the branch can work a shared register. Other registers belong to whoever opened them. */
    private static boolean mayOperate(AccessContext context, Session session) {
        var owner = session.mode() == CashMode.SHARED ? context.personId() : session.openedBy();
        return context.allows(Permission.CASH_OPERATE, session.branchId(), owner);
    }

    private static UUID registerToOpen(List<RegisterView> registers, CashMode mode, UUID requested) {
        if (requested != null && mode != CashMode.SHARED) {
            return registers.stream().filter(item -> item.id().equals(requested)).findFirst().orElseThrow(DomainException::notFound).id();
        }
        if (mode == CashMode.MULTIPLE && registers.size() > 1) {
            throw new DomainException(Kind.UNPROCESSABLE, "REGISTER_REQUIRED", "Elige qué caja vas a abrir.");
        }
        return registers.stream().filter(RegisterView::isDefault).findFirst().orElseThrow(DomainException::notFound).id();
    }

    private void requireBranchAccess(AccessContext context, UUID branchId) {
        var personId = context.personId();
        var allowed = context.allows(Permission.SALES_SELL, branchId, personId)
                || context.allows(Permission.CASH_OPERATE, branchId, personId)
                || context.allows(Permission.CASH_VIEW, branchId, personId);
        if (!allowed) {
            throw DomainException.forbidden();
        }
    }

    private long expectedCash(UUID businessId, Session session) {
        var cashSales = cashOf(store.salesByMethod(businessId, session.id())) + cashOf(store.collectionsByMethod(businessId, session.id()));
        return session.openingCents() + cashSales
                + store.manualTotal(businessId, session.id(), ManualMovement.CASH_IN)
                - store.manualTotal(businessId, session.id(), ManualMovement.CASH_OUT)
                - store.sessionSupplierPayments(businessId, session.id())
                - store.sessionRefunds(businessId, session.id())
                - store.sessionCommissionPayments(businessId, session.id());
    }

    /** Whoever counts the money only sees the expected amount with permission, so the count stays honest. */
    private SessionView toView(AccessContext context, Session session) {
        return view(session, context.allows(Permission.CASH_VIEW, session.branchId(), session.openedBy()) || session.status() == SessionStatus.CLOSED, context);
    }

    private SessionView toClosedView(AccessContext context, Session session) {
        return view(session, true, context);
    }

    private SessionView view(Session session, boolean showTotals, AccessContext context) {
        var businessId = context.businessId();
        var open = session.status() == SessionStatus.OPEN;
        Long expected = null;
        if (showTotals) {
            expected = open ? Long.valueOf(expectedCash(businessId, session)) : session.expectedCents();
        }
        return new SessionView(
                session.id(), session.registerId(), session.registerName(), session.branchId(), session.mode(), session.status(), session.openedBy(),
                session.openedByName(), session.openedAt(), session.openingCents(), session.closedAt(), session.closedByName(), expected, session.countedCents(),
                session.differenceCents(), session.closingNote(),
                showTotals ? store.salesByMethod(businessId, session.id()) : List.of(),
                showTotals ? Long.valueOf(store.manualTotal(businessId, session.id(), ManualMovement.CASH_IN)) : null,
                showTotals ? Long.valueOf(store.manualTotal(businessId, session.id(), ManualMovement.CASH_OUT)) : null,
                showTotals ? store.collectionsByMethod(businessId, session.id()) : List.of(),
                showTotals ? Long.valueOf(store.sessionSupplierPayments(businessId, session.id())) : null,
                showTotals ? Long.valueOf(store.sessionRefunds(businessId, session.id())) : null,
                showTotals ? Long.valueOf(store.sessionCommissionPayments(businessId, session.id())) : null);
    }
}
