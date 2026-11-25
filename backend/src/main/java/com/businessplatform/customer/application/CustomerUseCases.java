package com.businessplatform.customer.application;

import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.common.DomainException;
import com.businessplatform.customer.CustomerDirectory;
import com.businessplatform.customer.application.port.CustomerStore;
import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerRequirements;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import com.businessplatform.customer.domain.CustomerModels.Moment;
import com.businessplatform.customer.domain.CustomerRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import com.businessplatform.wholesale.WholesalePricing;
import java.util.Objects;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Customers belong to the whole business, not to one branch. Whoever sells can note a new customer at the counter;
 * only whoever authorizes credit sets a limit or changes a customer's details.
 */
@Service
public class CustomerUseCases implements CustomerDirectory {

    private static final int SEARCH_LIMIT = 100;

    private final CustomerStore store;
    private final WholesalePricing wholesale;

    public CustomerUseCases(CustomerStore store, WholesalePricing wholesale) {
        this.store = store;
        this.wholesale = wholesale;
    }

    public List<CustomerSummary> search(AccessContext context, String text, boolean owing, boolean largestDebtFirst, UUID customerTypeId) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE, Permission.REPORT_VIEW);
        return store.search(context.businessId(), text == null ? "" : text, owing, largestDebtFirst, customerTypeId, SEARCH_LIMIT);
    }

    public CustomerDetail detail(AccessContext context, UUID customerId) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE, Permission.REPORT_VIEW);
        return store.find(context.businessId(), customerId).orElseThrow(DomainException::notFound);
    }

    public UUID create(AccessContext context, CustomerDraft draft) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE);
        var clean = CustomerRules.validated(draft);
        CustomerRules.requireComplete(store.requirements(context.businessId()), Moment.SAVE, clean.phone(), clean.documentNumber(), clean.address());
        if (clean.creditLimitCents() != null && !context.has(Permission.CREDIT_AUTHORIZE)) {
            throw DomainException.forbidden();
        }
        wholesale.requireAssignable(context, clean.customerTypeId());
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var id = store.insert(businessId, clean, context.personId()).orElseThrow(CustomerUseCases::documentTaken);
            store.recordEvent(businessId, context.personId(), "customer.created", id);
            return id;
        });
    }

    public void update(AccessContext context, UUID customerId, int version, CustomerDraft draft) {
        if (!context.has(Permission.CREDIT_AUTHORIZE)) {
            throw DomainException.forbidden();
        }
        var clean = CustomerRules.validated(draft);
        CustomerRules.requireComplete(store.requirements(context.businessId()), Moment.SAVE, clean.phone(), clean.documentNumber(), clean.address());
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.lock(businessId, customerId)) {
                throw DomainException.notFound();
            }
            var current = store.find(businessId, customerId).orElseThrow(DomainException::notFound);
            if (current.version() != version) {
                throw new DomainException(Kind.CONFLICT, "CUSTOMER_CHANGED", "Alguien más cambió este cliente. Ábrelo de nuevo.");
            }
            if (!Objects.equals(current.customerTypeId(), clean.customerTypeId())) {
                requireTypeChange(context, clean.customerTypeId());
            }
            if (!store.update(businessId, customerId, clean)) {
                throw documentTaken();
            }
            store.recordEvent(businessId, context.personId(), "customer.updated", customerId);
            return null;
        });
    }

    /** Changing someone's prices, also back to normal, is for whoever manages wholesale prices. */
    private void requireTypeChange(AccessContext context, UUID customerTypeId) {
        if (customerTypeId != null) {
            wholesale.requireAssignable(context, customerTypeId);
        } else if (!context.owner() && !context.has(Permission.PRICES_WHOLESALE_MANAGE)) {
            throw DomainException.forbidden();
        }
    }

    private static void requireAny(AccessContext context, Permission... permissions) {
        for (var permission : permissions) {
            if (context.has(permission)) {
                return;
            }
        }
        throw DomainException.forbidden();
    }

    private static DomainException documentTaken() {
        return new DomainException(Kind.CONFLICT, "CUSTOMER_DOCUMENT_TAKEN", "Ya hay un cliente con ese documento.");
    }

    public CustomerRequirements requirements(AccessContext context) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE, Permission.BUSINESS_CONFIGURE);
        return store.requirements(context.businessId());
    }

    public CustomerRequirements changeRequirements(AccessContext context, CustomerRequirements requirements) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        if (requirements.phone() == null || requirements.document() == null || requirements.address() == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_REQUIREMENTS", "Elige cuándo pedir cada dato.");
        }
        store.saveRequirements(context.businessId(), requirements, context.personId());
        return requirements;
    }

    @Override
    public Buyer buyer(UUID businessId, UUID customerId, boolean invoice) {
        var customer = store.find(businessId, customerId).orElseThrow(DomainException::notFound);
        if (invoice) {
            CustomerRules.requireComplete(store.requirements(businessId), Moment.INVOICE, customer.phone(), customer.documentNumber(), customer.address());
        }
        var type = customer.documentType() == null ? "NONE" : switch (customer.documentType()) {
            case DNI -> "DNI";
            case RUC -> "RUC";
            case CE -> "FOREIGNER_CARD";
        };
        var name = customer.kind() == CustomerKind.COMPANY ? customer.name().legalName() : customer.name().display();
        return new Buyer(customer.id(), type, customer.documentNumber(), name);
    }

    @Override
    public void requireForCredit(UUID businessId, UUID customerId) {
        var customer = store.find(businessId, customerId).orElseThrow(DomainException::notFound);
        CustomerRules.requireComplete(store.requirements(businessId), Moment.CREDIT, customer.phone(), customer.documentNumber(), customer.address());
    }
}
