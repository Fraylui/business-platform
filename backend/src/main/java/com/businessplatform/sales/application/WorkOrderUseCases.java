package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.common.PartyFields;
import com.businessplatform.sales.application.SaleUseCases.AgreedLine;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.WorkOrderStore;
import com.businessplatform.sales.application.port.WorkOrderStore.Held;
import com.businessplatform.sales.application.port.WorkOrderStore.Locked;
import com.businessplatform.sales.application.port.WorkOrderStore.NewItem;
import com.businessplatform.sales.application.port.WorkOrderStore.NewWorkOrder;
import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.sales.domain.WorkOrderModels.ApprovalMethod;
import com.businessplatform.sales.domain.WorkOrderModels.ItemDecision;
import com.businessplatform.sales.domain.WorkOrderModels.ReceivedItem;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderRequest;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderRow;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderSettings;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderStatus;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderView;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * A workshop receives something, offers jobs and parts, records how the customer answered each one, works only on what
 * was approved and charges only that, as a regular sale. Nothing here is ever edited: each step is a new record.
 */
@Service
public class WorkOrderUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private final WorkOrderStore store;
    private final SaleStore sales;
    private final SaleUseCases selling;
    private final Clock clock;

    public WorkOrderUseCases(WorkOrderStore store, SaleStore sales, SaleUseCases selling, Clock clock) {
        this.store = store;
        this.sales = sales;
        this.selling = selling;
        this.clock = clock;
    }

    public WorkOrderView receive(AccessContext context, WorkOrderRequest request) {
        requireEnabled(context);
        requireSeller(context, request.branchId());
        var customer = request.customer();
        var item = request.item();
        if (customer == null || item == null) {
            throw invalid("Completa los datos del cliente y de lo que se recibe.");
        }
        var firstNames = PartyFields.requiredName(customer.firstNames(), 80, "Escribe los nombres del cliente.");
        var paternal = PartyFields.optionalName(customer.paternalSurname(), 60, "El apellido paterno");
        var maternal = PartyFields.optionalName(customer.maternalSurname(), 60, "El apellido materno");
        var phone = PartyFields.phone(customer.phone());
        var description = required(item.description(), 120, "Escribe qué se recibe, por ejemplo: Moto Honda CB190.");
        var problem = required(request.problem(), 500, "Escribe qué pide el cliente.");
        if (item.mileage() != null && item.mileage() < 0) {
            throw invalid("Revisa el kilometraje.");
        }
        if (request.promisedOn() != null && request.promisedOn().isBefore(today())) {
            throw invalid("La fecha de entrega no puede ser pasada.");
        }
        var received = new ReceivedItem(
                description, optional(item.plate(), 20), optional(item.brand(), 60), optional(item.model(), 60), item.mileage(), optional(item.serial(), 60),
                optional(item.condition(), 500), optional(item.accessories(), 300));
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            if (!sales.branchExists(businessId, request.branchId())) {
                throw DomainException.notFound();
            }
            var id = UUID.randomUUID();
            store.insert(businessId, new NewWorkOrder(
                    id, store.nextNumber(businessId), request.branchId(), firstNames, paternal, maternal, phone, received, problem, request.promisedOn(),
                    context.personId()));
            return view(businessId, id);
        });
    }

    /** Offers jobs and parts at today's price; nothing leaves stock until the order is charged. */
    public WorkOrderView quote(AccessContext context, UUID orderId, List<LineRequest> lines) {
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var order = lockOpen(context, orderId);
            var quoted = selling.quote(context, order.branchId(), lines);
            store.insertItems(businessId, orderId, quoted.stream()
                    .map(line -> new NewItem(
                            UUID.randomUUID(), line.productId(), line.variantId(), line.presentationId(), line.productName(), line.variantName(),
                            line.presentationName(), line.quantity(), line.listPriceCents(), line.unitPriceCents(), line.totalCents(), line.attendedBy(),
                            line.serials()))
                    .toList(), context.personId());
            return view(businessId, orderId);
        });
    }

    /** Each item is answered once. A workshop may ask for the customer's signature on every approval. */
    public WorkOrderView decide(AccessContext context, UUID orderId, List<UUID> itemIds, ItemDecision decision, ApprovalMethod method, String note) {
        if (decision == ItemDecision.PENDING || itemIds.isEmpty()) {
            throw invalid("Elige qué aprobó o rechazó el cliente.");
        }
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            lockOpen(context, orderId);
            if (decision == ItemDecision.APPROVED && method != ApprovalMethod.SIGNED && store.settings(businessId).requireSignature()) {
                throw new DomainException(Kind.UNPROCESSABLE, "SIGNATURE_REQUIRED", "Este taller pide la firma del cliente en la orden impresa.");
            }
            var items = store.items(businessId, orderId);
            for (var itemId : new HashSet<>(itemIds)) {
                var item = items.stream().filter(held -> held.id().equals(itemId)).findFirst().orElseThrow(DomainException::notFound);
                if (item.decision() != ItemDecision.PENDING) {
                    throw new DomainException(Kind.CONFLICT, "ALREADY_DECIDED", "El cliente ya respondió por uno de estos trabajos.");
                }
                store.insertDecision(businessId, itemId, decision, method, clean(note), context.personId());
            }
            return view(businessId, orderId);
        });
    }

    /** Work starts and ends only on what was approved; cancelling needs a reason. */
    public WorkOrderView move(AccessContext context, UUID orderId, WorkOrderStatus status, String note) {
        if (status != WorkOrderStatus.IN_PROGRESS && status != WorkOrderStatus.READY && status != WorkOrderStatus.CANCELLED) {
            throw invalid("Ese paso no se elige a mano.");
        }
        if (status == WorkOrderStatus.CANCELLED && clean(note) == null) {
            throw new DomainException(Kind.INVALID, "NOTE_REQUIRED", "Escribe por qué se cancela la orden.");
        }
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            lockOpen(context, orderId);
            if (status != WorkOrderStatus.CANCELLED && store.items(businessId, orderId).stream().noneMatch(item -> item.decision() == ItemDecision.APPROVED)) {
                throw notApproved();
            }
            store.insertStatus(businessId, orderId, status, clean(note), null, context.personId());
            return view(businessId, orderId);
        });
    }

    /** Charges only what the customer approved, as a regular sale, once every item has an answer. */
    public WorkOrderView charge(AccessContext context, UUID orderId, SalePayment payment) {
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var order = lockOpen(context, orderId);
            var items = store.items(businessId, orderId);
            if (items.stream().anyMatch(item -> item.decision() == ItemDecision.PENDING)) {
                throw new DomainException(Kind.CONFLICT, "PENDING_APPROVAL", "Falta que el cliente responda por algunos trabajos.");
            }
            var approved = items.stream().filter(item -> item.decision() == ItemDecision.APPROVED).toList();
            if (approved.isEmpty()) {
                throw notApproved();
            }
            var sale = selling.recordAgreed(context, order.branchId(), approved.stream().map(WorkOrderUseCases::agreed).toList(), payment, null);
            store.insertStatus(businessId, orderId, WorkOrderStatus.DELIVERED, null, sale.id(), context.personId());
            return view(businessId, orderId);
        });
    }

    public WorkOrderView detail(AccessContext context, UUID orderId) {
        var order = store.find(context.businessId(), orderId).orElseThrow(DomainException::notFound);
        if (!context.allows(Permission.SALES_SELL, order.branchId(), context.personId())) {
            throw DomainException.notFound();
        }
        return order;
    }

    public List<WorkOrderRow> branchOrders(AccessContext context, UUID branchId) {
        requireEnabled(context);
        requireSeller(context, branchId);
        return store.branchOrders(context.businessId(), branchId);
    }

    public WorkOrderSettings settings(AccessContext context) {
        requireEnabled(context);
        return store.settings(context.businessId());
    }

    public void changeSettings(AccessContext context, WorkOrderSettings settings) {
        requireEnabled(context);
        if (!context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        store.saveSettings(context.businessId(), settings);
    }

    private static AgreedLine agreed(Held item) {
        return new AgreedLine(
                item.productId(), item.variantId(), item.presentationId(), item.quantity(), item.listPriceCents(), item.unitPriceCents(), item.serials(),
                item.attendedBy());
    }

    private Locked lockOpen(AccessContext context, UUID orderId) {
        var order = store.lock(context.businessId(), orderId).orElseThrow(DomainException::notFound);
        if (!context.allows(Permission.SALES_SELL, order.branchId(), context.personId())) {
            throw DomainException.notFound();
        }
        if (order.closed()) {
            throw new DomainException(Kind.CONFLICT, "WORK_ORDER_CLOSED", "Esta orden ya se entregó o se canceló.");
        }
        return order;
    }

    private void requireEnabled(AccessContext context) {
        if (!store.enabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "WORK_ORDERS_NOT_ENABLED", "Este negocio no tiene activadas las órdenes de trabajo.");
        }
    }

    /** Whoever sells at the branch may receive, quote and charge there. */
    private static void requireSeller(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
    }

    private WorkOrderView view(UUID businessId, UUID orderId) {
        return store.find(businessId, orderId).orElseThrow(DomainException::notFound);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static String required(String value, int max, String message) {
        var clean = clean(value);
        if (clean == null || clean.length() > max) {
            throw invalid(message);
        }
        return clean;
    }

    private static String optional(String value, int max) {
        var clean = clean(value);
        if (clean != null && clean.length() > max) {
            throw invalid("Uno de los datos de lo recibido es demasiado largo.");
        }
        return clean;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static DomainException notApproved() {
        return new DomainException(Kind.CONFLICT, "NOT_APPROVED", "Primero registra qué aprobó el cliente.");
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_WORK_ORDER", message);
    }
}
