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

    /** A file to hand over: its name as SUNAT names it, its type and its bytes. */
    public record ReceiptFile(String fileName, String contentType, byte[] content) {}

    /**
     * The signed XML, or the constancy SUNAT returned, for whoever may see that branch's sales. Another branch's receipt
     * reads as not found, so ids cannot be probed.
     */
    public ReceiptFile download(AccessContext context, UUID receiptId, boolean constancy) {
        var files = store.files(context.businessId(), receiptId).orElseThrow(DomainException::notFound);
        if (!mayRead(context, files.branchId())) {
            throw DomainException.notFound();
        }
        var ruc = store.profile(context.businessId()).ruc();
        var name = ruc + "-" + files.kind().code() + "-" + files.series() + "-" + files.number();
        if (!constancy) {
            return new ReceiptFile(name + ".xml", "application/xml", files.signedXml());
        }
        if (files.cdr() == null) {
            throw new DomainException(DomainException.Kind.NOT_FOUND, "NO_CONSTANCY_YET", "SUNAT todavía no envía la constancia de este comprobante.");
        }
        return new ReceiptFile("R-" + name + ".zip", "application/zip", files.cdr());
    }

    private static boolean mayRead(AccessContext context, UUID branchId) {
        return context.allows(Permission.SALES_SELL, branchId, context.personId()) || context.allows(Permission.REPORT_VIEW, branchId, context.personId());
    }

    public List<ReceiptRow> receiptsOfDay(AccessContext context, UUID branchId, LocalDate requestedDay) {
        if (!mayRead(context, branchId)) {
            throw DomainException.forbidden();
        }
        var day = requestedDay == null ? LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE)) : requestedDay;
        return store.receiptsOfDay(context.businessId(), branchId, day);
    }
}
