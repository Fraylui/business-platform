package com.businessplatform.customer.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.customer.application.port.CustomerStore;
import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import com.businessplatform.customer.domain.CustomerRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Customers belong to the whole business, not to one branch. Whoever sells can note a new customer at the counter;
 * only whoever authorizes credit sets a limit or changes a customer's details.
 */
@Service
public class CustomerUseCases {

    private static final int SEARCH_LIMIT = 100;

    private final CustomerStore store;

    public CustomerUseCases(CustomerStore store) {
        this.store = store;
    }

    public List<CustomerSummary> search(AccessContext context, String text, boolean owing, boolean largestDebtFirst) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE, Permission.REPORT_VIEW);
        return store.search(context.businessId(), text == null ? "" : text, owing, largestDebtFirst, SEARCH_LIMIT);
    }

    public CustomerDetail detail(AccessContext context, UUID customerId) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE, Permission.REPORT_VIEW);
        return store.find(context.businessId(), customerId).orElseThrow(DomainException::notFound);
    }

    public UUID create(AccessContext context, CustomerDraft draft) {
        requireAny(context, Permission.SALES_SELL, Permission.CREDIT_AUTHORIZE);
        var clean = CustomerRules.validated(draft);
        if (clean.creditLimitCents() != null && !context.has(Permission.CREDIT_AUTHORIZE)) {
            throw DomainException.forbidden();
        }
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
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            if (!store.lock(businessId, customerId)) {
                throw DomainException.notFound();
            }
            var current = store.find(businessId, customerId).orElseThrow(DomainException::notFound);
            if (current.version() != version) {
                throw new DomainException(Kind.CONFLICT, "CUSTOMER_CHANGED", "Alguien más cambió este cliente. Ábrelo de nuevo.");
            }
            if (!store.update(businessId, customerId, clean)) {
                throw documentTaken();
            }
            store.recordEvent(businessId, context.personId(), "customer.updated", customerId);
            return null;
        });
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
}
