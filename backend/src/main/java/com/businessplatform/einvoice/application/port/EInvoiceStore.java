package com.businessplatform.einvoice.application.port;

import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxRegime;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.EInvoiceModels;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** The business's tax profile, its sealed credentials, its series and its receipts, all in the business database. */
public interface EInvoiceStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean extraEnabled(UUID businessId);

    record TaxProfile(TaxRegime regime, String ruc, String legalName, String tradeName, String address, String ubigeo, String defaultDocument,
                      EInvoiceModels.IgvPlan igvPlan, int creditDays) {

        /** Days to pay an invoice on credit when the cashier does not say otherwise. */
        public static final int DEFAULT_CREDIT_DAYS = 15;

        public TaxProfile(TaxRegime regime, String ruc, String legalName, String tradeName, String address, String ubigeo, String defaultDocument,
                          EInvoiceModels.IgvPlan igvPlan) {
            this(regime, ruc, legalName, tradeName, address, ubigeo, defaultDocument, igvPlan, DEFAULT_CREDIT_DAYS);
        }

        public boolean complete() {
            return ruc != null && legalName != null && address != null && ubigeo != null;
        }
    }

    TaxProfile profile(UUID businessId);

    void saveProfile(UUID businessId, TaxProfile profile, UUID actorId);

    /** Sealed secrets stay sealed here; only the application opens them, and only to sign or to send. */
    record Credential(String environment, String solUser, byte[] solPasswordSealed, byte[] certificateSealed, byte[] certificatePasswordSealed,
                      String certificateSubject, LocalDate certificateValidUntil, Instant testedAt) {

        public boolean hasCertificate() {
            return certificateSealed != null;
        }

        public boolean hasSol() {
            return solUser != null;
        }
    }

    Credential credential(UUID businessId);

    void saveCertificate(UUID businessId, byte[] sealed, byte[] passwordSealed, String subject, LocalDate validUntil, UUID actorId);

    void saveSol(UUID businessId, String user, byte[] passwordSealed, UUID actorId);

    void saveEnvironment(UUID businessId, String environment, UUID actorId);

    record Series(UUID id, UUID branchId, String branchName, ReceiptKind kind, String series, long lastNumber) {
    }

    List<Series> series(UUID businessId);

    /** Gives every branch the four series it needs (receipts, invoices and a credit note series for each), keeping existing ones. */
    void ensureSeries(UUID businessId);

    record Taken(String series, long number) {
    }

    /** Takes the next number inside the caller's transaction: rolled back with it, never shared by two counters. */
    Optional<Taken> nextNumber(UUID businessId, UUID branchId, ReceiptKind kind, char letter);

    record ProductTax(TaxTreatment treatment, Integer rateBasisPoints, String unitCode, String code, boolean plasticBag) {
    }

    Map<UUID, ProductTax> productTaxes(UUID businessId, Collection<UUID> productIds);

    record NewReceipt(UUID id, ReceiptKind kind, String series, long number, String sourceType, UUID sourceId, UUID branchId, UUID correctsId,
                      Instant issuedAt, LocalDate issueDay, String buyerDocType, String buyerDocNumber, String buyerName,
                      long taxedCents, long exemptCents, long unaffectedCents, long taxCents, long payableCents,
                      String digest, byte[] signedXml, UUID issuedBy, long bagTaxCents, Integer taxRateBasisPoints, Long creditCents,
                      LocalDate creditDue) {
    }

    void insert(UUID businessId, NewReceipt receipt);

    record StoredReceipt(UUID id, ReceiptKind kind, String series, long number, UUID sourceId, UUID branchId, Instant issuedAt, LocalDate issueDay,
                         String buyerDocType, String buyerDocNumber, String buyerName, long taxedCents, long exemptCents, long unaffectedCents,
                         long taxCents, long payableCents, String digest, String status, String responseCode, String responseNote, long bagTaxCents,
                         Long creditCents, LocalDate creditDue) {
    }

    Optional<StoredReceipt> find(UUID businessId, UUID receiptId);

    Optional<StoredReceipt> findBySource(UUID businessId, UUID sourceId);

    /** A receipt waiting to be sent one by one (invoices and their credit notes), with what the sending needs. */
    record DueReceipt(UUID id, ReceiptKind kind, String series, long number, LocalDate issueDay, byte[] signedXml, int attempts) {
    }

    /**
     * Takes up to {@code limit} receipts due now and pushes their next attempt {@code lease} ahead, in a short
     * transaction of its own: a second instance skips them, and a crash only delays them until the lease ends.
     */
    List<DueReceipt> claimDue(UUID businessId, Instant now, Duration lease, int limit);

    void recordAnswer(UUID businessId, UUID receiptId, String status, String code, String note, byte[] cdr);

    void retryLater(UUID businessId, UUID receiptId, int attempts, Instant nextAttempt, String note);

    /** Whether anything still waits for the tax office: receipts not yet answered or summaries not yet closed. */
    boolean hasPendingWork(UUID businessId);

    void notePendingWork(UUID businessId);

    void clearPendingWork(UUID businessId);

    List<UUID> businessesWithPendingWork();

    void markTested(UUID businessId);

    /** A receipt or its credit note waiting to go in a daily summary, with the document it corrects when it is a note. */
    record SummaryCandidate(UUID id, ReceiptKind kind, String series, long number, LocalDate issueDay, String buyerDocType, String buyerDocNumber,
                            long taxedCents, long exemptCents, long unaffectedCents, long taxCents, long payableCents,
                            ReceiptKind correctedKind, String correctedSeries, Long correctedNumber, int taxRateBasisPoints, long bagTaxCents) {
    }

    /**
     * Receipts issued before {@code before} and not yet summarized, oldest day first, locked for the caller's
     * transaction. A credit note waits until the receipt it corrects was accepted.
     */
    List<SummaryCandidate> summaryCandidates(UUID businessId, LocalDate before, int limit);

    int nextBatchSequence(UUID businessId, String kind, LocalDate generatedOn);

    void insertBatch(UUID businessId, UUID batchId, String kind, LocalDate documentsDay, LocalDate generatedOn, int sequence, byte[] signedXml,
                     Collection<UUID> receiptIds);

    record DueBatch(UUID id, String kind, LocalDate generatedOn, int sequence, String status, String ticket, byte[] signedXml, int attempts) {
    }

    List<DueBatch> claimDueBatches(UUID businessId, Instant now, Duration lease, int limit);

    void batchSent(UUID businessId, UUID batchId, String ticket, Instant nextAttempt);

    void batchRetry(UUID businessId, UUID batchId, int attempts, Instant nextAttempt, String note);

    /** Closes the batch and moves its receipts: accepted ones to their final status, refused ones back to wait or to rejected. */
    void batchSettled(UUID businessId, UUID batchId, boolean accepted, String code, String note, byte[] cdr, int maxSummaryAttempts);

    /** True only for the first caller of the day: the daily review runs once per business and day. */
    boolean claimDailyReview(UUID businessId, LocalDate today);

    /** Credit notes whose corrected receipt was rejected can never be sent: they are closed as rejected. Returns how many. */
    int closeOrphanNotes(UUID businessId);

    /** Documents still not answered whose last day to send is {@code lastInvoiceDay} or {@code lastReceiptDay} or earlier. */
    int dueSoon(UUID businessId, LocalDate invoicesIssuedOnOrBefore, LocalDate receiptsIssuedOnOrBefore);

    /** How a product is taxed: empty means the product does not exist. */
    Optional<ProductTax> productTax(UUID businessId, UUID productId);

    void saveProductTax(UUID businessId, UUID productId, TaxTreatment treatment, Integer rateBasisPoints, boolean plasticBag, UUID actorId);

    /** One line of the day's list: what it is, for whom, how much, and where it stands with SUNAT. */
    record ReceiptRow(UUID id, ReceiptKind kind, String series, long number, Instant issuedAt, String buyerName, long payableCents,
                      String status, String responseNote, UUID sourceId) {
    }

    List<ReceiptRow> receiptsOfDay(UUID businessId, UUID branchId, LocalDate day);

    /** The files a receipt leaves: the signed XML always, and SUNAT's constancy (CDR) once it answered. */
    record ReceiptFiles(UUID branchId, ReceiptKind kind, String series, long number, byte[] signedXml, byte[] cdr) {
    }

    Optional<ReceiptFiles> files(UUID businessId, UUID receiptId);
}
