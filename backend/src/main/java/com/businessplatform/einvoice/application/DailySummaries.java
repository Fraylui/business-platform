package com.businessplatform.einvoice.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.EInvoiceStore.DueBatch;
import com.businessplatform.einvoice.application.port.EInvoiceStore.SummaryCandidate;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer;
import com.businessplatform.einvoice.application.port.UblWriter;
import com.businessplatform.einvoice.domain.DailySummary;
import com.businessplatform.einvoice.domain.EInvoiceModels.SunatOutcome;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import com.businessplatform.tenancy.SecretSealer;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Receipts go to the tax office in daily summaries: those of days already closed are grouped by issue day (500 at most
 * per summary), signed and sent; SUNAT answers with a ticket, and the result is asked for on later runs.
 */
final class DailySummaries {

    private static final Logger LOG = LoggerFactory.getLogger(DailySummaries.class);
    /** How many times a receipt may ride in a refused summary before it is given up and the owner told. */
    static final int MAX_SUMMARY_ATTEMPTS = 3;
    private static final Duration LEASE = Duration.ofMinutes(10);
    private static final int BATCH = 20;

    private final EInvoiceStore store;
    private final ElectronicReceiptChannel channel;
    private final SecretSealer sealer;
    private final OwnerNotices notices;
    private final Clock clock;
    private final UblWriter writer;
    private final BusinessSigning signing;

    DailySummaries(EInvoiceStore store, ElectronicReceiptChannel channel, SecretSealer sealer, OwnerNotices notices, Clock clock, UblWriter writer,
                   BusinessSigning signing) {
        this.store = store;
        this.channel = channel;
        this.sealer = sealer;
        this.notices = notices;
        this.clock = clock;
        this.writer = writer;
        this.signing = signing;
    }

    /** Prepares the summaries that are due, sends them and asks for their results. Returns how many were settled. */
    int summarize(UUID businessId) {
        var today = LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE));
        var profile = store.profile(businessId);
        if (!profile.complete() || !store.credential(businessId).hasCertificate()) {
            return 0;
        }
        var issuer = new ReceiptDocument.Issuer(profile.ruc(), profile.legalName(), profile.tradeName(), profile.address(), profile.ubigeo());
        // One transaction per summary, so a crash leaves no receipt half-summarized.
        while (store.inTransaction(businessId, () -> prepareOne(businessId, issuer, today))) {
            // Keep going while there are more days or more than 500 receipts waiting.
        }

        var settled = 0;
        var access = SunatAnswers.access(store, sealer, businessId);
        for (var batch : store.claimDueBatches(businessId, clock.instant(), LEASE, BATCH)) {
            var fileName = profile.ruc() + "-RC-" + batch.generatedOn().toString().replace("-", "") + "-" + batch.sequence();
            settled += "SIGNED".equals(batch.status()) ? send(businessId, access, batch, fileName) : ask(businessId, access, batch, fileName);
        }
        return settled;
    }

    /** Builds and signs the next summary. Returns true when more receipts are still waiting for one. */
    private boolean prepareOne(UUID businessId, ReceiptDocument.Issuer issuer, LocalDate today) {
        var candidates = store.summaryCandidates(businessId, today, DailySummary.MAX_LINES);
        if (candidates.isEmpty()) {
            return false;
        }
        var day = candidates.getFirst().issueDay();
        var sameDay = candidates.stream().filter(candidate -> candidate.issueDay().equals(day)).toList();
        var sequence = store.nextBatchSequence(businessId, "SUMMARY", today);
        var summary = new DailySummary(issuer, day, today, sequence, sameDay.stream().map(DailySummaries::line).toList());
        var signed = signing.sign(businessId, writer.write(summary));
        store.insertBatch(businessId, UUID.randomUUID(), "SUMMARY", day, today, sequence, signed.xml(), sameDay.stream().map(SummaryCandidate::id).toList());
        return candidates.size() == DailySummary.MAX_LINES || sameDay.size() < candidates.size();
    }

    private static DailySummary.SummaryLine line(SummaryCandidate candidate) {
        return new DailySummary.SummaryLine(candidate.kind(), candidate.series(), candidate.number(), candidate.buyerDocType(), candidate.buyerDocNumber(), 1,
                candidate.taxedCents(), candidate.exemptCents(), candidate.unaffectedCents(), candidate.taxCents(), candidate.payableCents(),
                candidate.correctedKind(), candidate.correctedSeries(), candidate.correctedNumber(), candidate.taxRateBasisPoints(), candidate.bagTaxCents());
    }

    private int send(UUID businessId, ElectronicReceiptChannel.Access access, DueBatch batch, String fileName) {
        var answer = channel.sendSummary(access, fileName, batch.signedXml());
        if (answer.ticket() != null) {
            store.batchSent(businessId, batch.id(), answer.ticket(), clock.instant().plus(Duration.ofMinutes(1)));
            return 0;
        }
        if (EInvoiceRules.outcome(answer.code()) == SunatOutcome.REJECTED) {
            return refused(businessId, batch, fileName, answer);
        }
        retry(businessId, batch, answer);
        return 0;
    }

    private int ask(UUID businessId, ElectronicReceiptChannel.Access access, DueBatch batch, String fileName) {
        var answer = channel.status(access, batch.ticket());
        return switch (EInvoiceRules.outcome(answer.code())) {
            case ACCEPTED, OBSERVED, ALREADY_RECEIVED -> {
                store.batchSettled(businessId, batch.id(), true, answer.code(), SunatAnswers.note(answer), answer.cdr(), MAX_SUMMARY_ATTEMPTS);
                yield 1;
            }
            case REJECTED -> refused(businessId, batch, fileName, answer);
            // 98 means SUNAT is still working on it; no answer means we ask again later.
            case RETRY -> {
                retry(businessId, batch, answer);
                yield 0;
            }
        };
    }

    private int refused(UUID businessId, DueBatch batch, String fileName, Answer answer) {
        store.batchSettled(businessId, batch.id(), false, answer.code(), SunatAnswers.note(answer), answer.cdr(), MAX_SUMMARY_ATTEMPTS);
        LOG.warn("SUNAT refused summary {} with code {}", fileName, answer.code());
        notices.tellOwners(businessId, "SUNAT rechazó un resumen de boletas",
                "Motivo: %s. Volveremos a enviar esas boletas en el siguiente resumen.".formatted(SunatAnswers.shorten(answer.description())), "/ventas");
        return 1;
    }

    private void retry(UUID businessId, DueBatch batch, Answer answer) {
        var attempts = batch.attempts() + 1;
        store.batchRetry(businessId, batch.id(), attempts, clock.instant().plus(SunatAnswers.waitAfter(attempts)), SunatAnswers.note(answer));
    }
}
