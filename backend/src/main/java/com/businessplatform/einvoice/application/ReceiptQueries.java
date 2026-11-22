package com.businessplatform.einvoice.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.EInvoiceStore.ReceiptRow;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Reading the receipts already issued, for whoever may see the sales of that branch. */
@Service
public class ReceiptQueries {

    private final EInvoiceStore store;
    private final Clock clock;

    public ReceiptQueries(EInvoiceStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public List<ReceiptRow> receiptsOfDay(AccessContext context, UUID branchId, LocalDate requestedDay) {
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId()) && !context.allows(Permission.REPORT_VIEW, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var day = requestedDay == null ? LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE)) : requestedDay;
        return store.receiptsOfDay(context.businessId(), branchId, day);
    }
}
