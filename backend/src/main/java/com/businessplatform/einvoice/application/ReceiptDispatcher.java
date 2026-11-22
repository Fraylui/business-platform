package com.businessplatform.einvoice.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.EInvoiceStore.DueReceipt;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Access;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptStatus;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.tenancy.SecretSealer;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Sends invoices and their credit notes to the tax office after the sale commits, reads each answer, and retries what
 * got no answer. Nothing here ever runs inside a sale: a slow or absent tax office never holds up the counter.
 */
@Service
public class ReceiptDispatcher {

    private static final Logger LOG = LoggerFactory.getLogger(ReceiptDispatcher.class);
    static final List<Duration> RETRIES = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6));
    /** After this many attempts with no answer, the owner hears about it, once. */
    static final int TELL_OWNER_AFTER = 4;
    private static final Duration LEASE = Duration.ofMinutes(10);
    private static final int BATCH = 20;

    private final EInvoiceStore store;
    private final ElectronicReceiptChannel channel;
    private final SecretSealer sealer;
    private final OwnerNotices notices;
    private final Clock clock;
    private final ExecutorService soon = Executors.newVirtualThreadPerTaskExecutor();

    private final boolean sendAfterSale;

    public ReceiptDispatcher(EInvoiceStore store, ElectronicReceiptChannel channel, SecretSealer sealer, OwnerNotices notices, Clock clock,
                             @Value("${platform.einvoice.send-after-sale:true}") boolean sendAfterSale) {
        this.sendAfterSale = sendAfterSale;
        this.store = store;
        this.channel = channel;
        this.sealer = sealer;
        this.notices = notices;
        this.clock = clock;
    }

    /** Called after a sale commits: try right away, without making anyone wait. */
    public void sendSoon(UUID businessId) {
        if (!sendAfterSale) {
            return;
        }
        soon.execute(() -> {
            try {
                send(businessId);
            } catch (RuntimeException failure) {
                LOG.warn("Sending receipts right after the sale failed for business {}; the schedule will retry", businessId, failure);
            }
        });
    }

    /** Sends what is due in one business and returns how many receipts got an answer. */
    public int send(UUID businessId) {
        var answered = 0;
        List<DueReceipt> due;
        do {
            due = store.claimDue(businessId, clock.instant(), LEASE, BATCH);
            if (due.isEmpty()) {
                break;
            }
            var access = access(businessId);
            for (var receipt : due) {
                if (sendOne(businessId, access, receipt)) {
                    answered++;
                }
            }
        } while (due.size() == BATCH);
        if (!store.hasPendingWork(businessId)) {
            store.clearPendingWork(businessId);
        }
        return answered;
    }

    private boolean sendOne(UUID businessId, Access access, DueReceipt receipt) {
        var ruc = access.ruc();
        var fileName = ruc + "-" + receipt.kind().code() + "-" + receipt.series() + "-" + receipt.number();
        var answer = channel.sendBill(access, fileName, receipt.signedXml());
        var outcome = EInvoiceRules.outcome(answer.code());
        var note = note(answer);
        switch (outcome) {
            case ACCEPTED -> store.recordAnswer(businessId, receipt.id(), ReceiptStatus.ACCEPTED.name(), answer.code(), note, answer.cdr());
            case OBSERVED -> store.recordAnswer(businessId, receipt.id(), ReceiptStatus.OBSERVED.name(), answer.code(), note, answer.cdr());
            // The number only exists because this platform sent it before and the answer was lost: SUNAT has it.
            case ALREADY_RECEIVED -> store.recordAnswer(businessId, receipt.id(), ReceiptStatus.ACCEPTED.name(), answer.code(),
                    "SUNAT ya tenía este comprobante registrado.", answer.cdr());
            case REJECTED -> {
                store.recordAnswer(businessId, receipt.id(), ReceiptStatus.REJECTED.name(), answer.code(), note, answer.cdr());
                notices.tellOwners(businessId, "SUNAT rechazó %s-%d".formatted(receipt.series(), receipt.number()),
                        "Motivo: %s. Emite un comprobante nuevo con los datos corregidos.".formatted(shorten(answer.description())), "/ventas");
            }
            case RETRY -> {
                var attempts = receipt.attempts() + 1;
                var wait = RETRIES.get(Math.min(attempts, RETRIES.size()) - 1);
                store.retryLater(businessId, receipt.id(), attempts, clock.instant().plus(wait), note);
                if (attempts == TELL_OWNER_AFTER) {
                    notices.tellOwners(businessId, "%s-%d aún no llega a SUNAT".formatted(receipt.series(), receipt.number()),
                            "Seguimos intentando. Si sigue así, revisa tu usuario SOL en Ajustes → Facturación electrónica.", "/ajustes");
                }
                return false;
            }
        }
        return true;
    }

    private Access access(UUID businessId) {
        var profile = store.profile(businessId);
        var credential = store.credential(businessId);
        var production = "PRODUCTION".equals(credential.environment());
        var password = production && credential.hasSol()
                ? sealer.open(credential.solPasswordSealed(), EInvoiceSetupUseCases.solContext(businessId)) : null;
        return new Access(production, profile.ruc(), credential.solUser(), password);
    }

    private static String note(ElectronicReceiptChannel.Answer answer) {
        var text = answer.description() == null ? "" : answer.description();
        if (!answer.notes().isEmpty()) {
            text = text + (text.isEmpty() ? "" : " · ") + String.join(" · ", answer.notes());
        }
        return text.isBlank() ? null : text;
    }

    private static String shorten(String text) {
        if (text == null || text.isBlank()) {
            return "sin detalle";
        }
        return text.length() > 160 ? text.substring(0, 160) + "…" : text;
    }
}
