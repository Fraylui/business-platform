package com.businessplatform.einvoice.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.domain.Deadlines;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Once a day per business: closes notes that can never go, warns about documents whose deadline is tomorrow or today,
 * and about a certificate that ends within 30 days, before it stops the counter. Each notice reaches the owner at most
 * once a day.
 */
final class DailyReview {

    private final EInvoiceStore store;
    private final OwnerNotices notices;
    private final Clock clock;

    DailyReview(EInvoiceStore store, OwnerNotices notices, Clock clock) {
        this.store = store;
        this.notices = notices;
        this.clock = clock;
    }

    void review(UUID businessId) {
        var today = LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE));
        if (!store.claimDailyReview(businessId, today)) {
            return;
        }
        var orphans = store.closeOrphanNotes(businessId);
        if (orphans > 0) {
            notices.tellOwners(businessId, "%d nota(s) de crédito no se enviaron".formatted(orphans),
                    "SUNAT rechazó el comprobante que corrigen. Revisa esas ventas con tu contador.", "/ventas");
        }
        var deadlines = Deadlines.standard();
        var soon = store.dueSoon(businessId, today.minusDays(deadlines.invoiceDays() - 1L), today.minusDays(deadlines.receiptDays() - 1L));
        if (soon > 0) {
            notices.tellOwners(businessId, "%d comprobante(s) vencen su plazo para SUNAT".formatted(soon),
                    "Seguimos intentando enviarlos. Si SUNAT no responde, revísalos en Ajustes → Facturación electrónica.", "/ajustes");
        }
        var until = store.credential(businessId).certificateValidUntil();
        if (until != null && !until.isAfter(today.plusDays(30))) {
            notices.tellOwners(businessId, until.isBefore(today) ? "Tu certificado digital venció" : "Tu certificado digital vence el %s".formatted(until),
                    "Pide uno nuevo en SUNAT y súbelo en Ajustes → Facturación electrónica para seguir emitiendo.", "/ajustes");
        }
    }
}
