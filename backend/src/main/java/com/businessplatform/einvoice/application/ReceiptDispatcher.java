package com.businessplatform.einvoice.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.EInvoiceStore.DueReceipt;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Access;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptStatus;
import com.businessplatform.einvoice.application.port.UblWriter;
import com.businessplatform.einvoice.domain.DailySummary;
import com.businessplatform.einvoice.domain.Deadlines;
import com.businessplatform.einvoice.domain.EInvoiceModels.SunatOutcome;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import java.time.LocalDate;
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
    private final UblWriter writer;
    private final BusinessSigning signing;

    public ReceiptDispatcher(EInvoiceStore store, ElectronicReceiptChannel channel, SecretSealer sealer, OwnerNotices notices, Clock clock,
                             @Value("${platform.einvoice.send-after-sale:true}") boolean sendAfterSale, UblWriter writer, BusinessSigning signing) {
        this.writer = writer;
        this.signing = signing;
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
        answered += summarize(businessId);
        review(businessId);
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

    /** How many times a receipt may ride in a refused summary before it is given up and the owner told. */
    static final int MAX_SUMMARY_ATTEMPTS = 3;

    /**
     * Receipts go to the tax office in daily summaries: those of days already closed are grouped by issue day (500 at
     * most per summary), signed and sent; SUNAT answers with a ticket, and the result is asked for on later runs.
     */
    int summarize(UUID businessId) {
        var today = LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE));
        var profile = store.profile(businessId);
        if (!profile.complete() || !store.credential(businessId).hasCertificate()) {
            return 0;
        }
        var issuer = new ReceiptDocument.Issuer(profile.ruc(), profile.legalName(), profile.tradeName(), profile.address(), profile.ubigeo());
        // Prepare: one transaction per summary, so a crash leaves no receipt half-summarized.
        boolean more;
        do {
            more = store.inTransaction(businessId, () -> {
                var candidates = store.summaryCandidates(businessId, today, DailySummary.MAX_LINES);
                if (candidates.isEmpty()) {
                    return false;
                }
                var day = candidates.getFirst().issueDay();
                var sameDay = candidates.stream().filter(candidate -> candidate.issueDay().equals(day)).toList();
                var sequence = store.nextBatchSequence(businessId, "SUMMARY", today);
                var summary = new DailySummary(issuer, day, today, sequence, sameDay.stream().map(candidate -> new DailySummary.SummaryLine(
                        candidate.kind(), candidate.series(), candidate.number(), candidate.buyerDocType(), candidate.buyerDocNumber(), 1,
                        candidate.taxedCents(), candidate.exemptCents(), candidate.unaffectedCents(), candidate.taxCents(), candidate.payableCents(),
                        candidate.correctedKind(), candidate.correctedSeries(), candidate.correctedNumber(), candidate.taxRateBasisPoints(),
                        candidate.bagTaxCents())).toList());
                var signed = signing.sign(businessId, writer.write(summary));
                store.insertBatch(businessId, UUID.randomUUID(), "SUMMARY", day, today, sequence, signed.xml(),
                        sameDay.stream().map(EInvoiceStore.SummaryCandidate::id).toList());
                return candidates.size() == DailySummary.MAX_LINES || sameDay.size() < candidates.size();
            });
        } while (more);

        var settled = 0;
        var access = access(businessId);
        for (var batch : store.claimDueBatches(businessId, clock.instant(), LEASE, BATCH)) {
            var fileName = profile.ruc() + "-RC-" + batch.generatedOn().toString().replace("-", "") + "-" + batch.sequence();
            if ("SIGNED".equals(batch.status())) {
                var answer = channel.sendSummary(access, fileName, batch.signedXml());
                if (answer.ticket() != null) {
                    store.batchSent(businessId, batch.id(), answer.ticket(), clock.instant().plus(Duration.ofMinutes(1)));
                } else if (EInvoiceRules.outcome(answer.code()) == SunatOutcome.REJECTED) {
                    settled += refused(businessId, batch, fileName, answer);
                } else {
                    retry(businessId, batch, answer);
                }
                continue;
            }
            var answer = channel.status(access, batch.ticket());
            switch (EInvoiceRules.outcome(answer.code())) {
                case ACCEPTED, OBSERVED, ALREADY_RECEIVED -> {
                    store.batchSettled(businessId, batch.id(), true, answer.code(), note(answer), answer.cdr(), MAX_SUMMARY_ATTEMPTS);
                    settled++;
                }
                case REJECTED -> settled += refused(businessId, batch, fileName, answer);
                // 98 means SUNAT is still working on it; no answer means we ask again later.
                case RETRY -> retry(businessId, batch, answer);
            }
        }
        return settled;
    }

    private int refused(UUID businessId, EInvoiceStore.DueBatch batch, String fileName, ElectronicReceiptChannel.Answer answer) {
        store.batchSettled(businessId, batch.id(), false, answer.code(), note(answer), answer.cdr(), MAX_SUMMARY_ATTEMPTS);
        LOG.warn("SUNAT refused summary {} with code {}", fileName, answer.code());
        notices.tellOwners(businessId, "SUNAT rechaz\u00f3 un resumen de boletas",
                "Motivo: %s. Volveremos a enviar esas boletas en el siguiente resumen.".formatted(shorten(answer.description())), "/ventas");
        return 1;
    }

    private void retry(UUID businessId, EInvoiceStore.DueBatch batch, ElectronicReceiptChannel.Answer answer) {
        var attempts = batch.attempts() + 1;
        store.batchRetry(businessId, batch.id(), attempts, clock.instant().plus(RETRIES.get(Math.min(attempts, RETRIES.size()) - 1)), note(answer));
    }

    /**
     * Once a day per business: closes notes that can never go, warns about documents whose deadline is tomorrow or
     * today, and about a certificate that ends within 30 days, before it stops the counter.
     */
    void review(UUID businessId) {
        var today = LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE));
        if (!store.claimDailyReview(businessId, today)) {
            return;
        }
        var orphans = store.closeOrphanNotes(businessId);
        if (orphans > 0) {
            notices.tellOwners(businessId, "%d nota(s) de cr\u00e9dito no se enviaron".formatted(orphans),
                    "SUNAT rechaz\u00f3 el comprobante que corrigen. Revisa esas ventas con tu contador.", "/ventas");
        }
        var deadlines = Deadlines.standard();
        var soon = store.dueSoon(businessId, today.minusDays(deadlines.invoiceDays() - 1L), today.minusDays(deadlines.receiptDays() - 1L));
        if (soon > 0) {
            notices.tellOwners(businessId, "%d comprobante(s) vencen su plazo para SUNAT".formatted(soon),
                    "Seguimos intentando enviarlos. Si SUNAT no responde, rev\u00edsalos en Ajustes \u2192 Facturaci\u00f3n electr\u00f3nica.", "/ajustes");
        }
        var until = store.credential(businessId).certificateValidUntil();
        if (until != null && !until.isAfter(today.plusDays(30))) {
            notices.tellOwners(businessId, until.isBefore(today) ? "Tu certificado digital venci\u00f3" : "Tu certificado digital vence el %s".formatted(until),
                    "Pide uno nuevo en SUNAT y s\u00fabelo en Ajustes \u2192 Facturaci\u00f3n electr\u00f3nica para seguir emitiendo.", "/ajustes");
        }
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
