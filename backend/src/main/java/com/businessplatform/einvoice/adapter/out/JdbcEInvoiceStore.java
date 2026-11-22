package com.businessplatform.einvoice.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxRegime;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.EInvoiceModels;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcEInvoiceStore implements EInvoiceStore {

    private static final String RECEIPT_COLUMNS = """
            id, kind, series, number, source_id, branch_id, issued_at, issue_day, buyer_doc_type, buyer_doc_number, buyer_name,
            taxed_cents, exempt_cents, unaffected_cents, tax_cents, payable_cents, digest, status, response_code, response_note, bag_tax_cents,
            credit_cents, credit_due""";

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcEInvoiceStore(TenancyService tenancy, AuditLog audit) {
        this.tenancy = tenancy;
        this.audit = audit;
    }

    private void audited(UUID businessId, UUID actorId, String action) {
        audit.recordByUser(jdbc(businessId), actorId, action, "business", businessId.toString());
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public boolean extraEnabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'ELECTRONIC_INVOICING')", Boolean.class));
    }

    @Override
    public TaxProfile profile(UUID businessId) {
        return jdbc(businessId).queryForObject(
                "SELECT regime, ruc, legal_name, trade_name, address, ubigeo, default_document, igv_plan, credit_days FROM tax_profile",
                (row, i) -> new TaxProfile(TaxRegime.valueOf(row.getString("regime")), row.getString("ruc"), row.getString("legal_name"),
                        row.getString("trade_name"), row.getString("address"), row.getString("ubigeo"), row.getString("default_document"),
                        EInvoiceModels.IgvPlan.valueOf(row.getString("igv_plan")), row.getInt("credit_days")));
    }

    @Override
    public void saveProfile(UUID businessId, TaxProfile profile, UUID actorId) {
        jdbc(businessId).update("""
                UPDATE tax_profile SET regime = ?, ruc = ?, legal_name = ?, trade_name = ?, address = ?, ubigeo = ?, default_document = ?, igv_plan = ?, credit_days = ?,
                       updated_at = now()
                """, profile.regime().name(), profile.ruc(), profile.legalName(), profile.tradeName(), profile.address(), profile.ubigeo(),
                profile.defaultDocument(), profile.igvPlan().name(), profile.creditDays());
        audited(businessId, actorId, "einvoice.profile_changed");
    }

    @Override
    public Credential credential(UUID businessId) {
        return jdbc(businessId).queryForObject("""
                SELECT environment, sol_user, sol_password_sealed, certificate_sealed, certificate_password_sealed,
                       certificate_subject, certificate_valid_until, tested_at
                FROM einvoice_credential
                """, (row, i) -> new Credential(row.getString("environment"), row.getString("sol_user"), row.getBytes("sol_password_sealed"),
                row.getBytes("certificate_sealed"), row.getBytes("certificate_password_sealed"), row.getString("certificate_subject"),
                row.getObject("certificate_valid_until", LocalDate.class),
                Optional.ofNullable(row.getTimestamp("tested_at")).map(Timestamp::toInstant).orElse(null)));
    }

    @Override
    public void saveCertificate(UUID businessId, byte[] sealed, byte[] passwordSealed, String subject, LocalDate validUntil, UUID actorId) {
        jdbc(businessId).update("""
                UPDATE einvoice_credential SET certificate_sealed = ?, certificate_password_sealed = ?, certificate_subject = ?,
                       certificate_valid_until = ?, tested_at = NULL, updated_by = ?, updated_at = now()
                """, sealed, passwordSealed, subject, Date.valueOf(validUntil), actorId);
        audited(businessId, actorId, "einvoice.certificate_changed");
    }

    @Override
    public void saveSol(UUID businessId, String user, byte[] passwordSealed, UUID actorId) {
        jdbc(businessId).update("""
                UPDATE einvoice_credential SET sol_user = ?, sol_password_sealed = ?, tested_at = NULL, updated_by = ?, updated_at = now()
                """, user, passwordSealed, actorId);
        audited(businessId, actorId, "einvoice.sol_changed");
    }

    @Override
    public void saveEnvironment(UUID businessId, String environment, UUID actorId) {
        jdbc(businessId).update("UPDATE einvoice_credential SET environment = ?, updated_by = ?, updated_at = now()", environment, actorId);
        audited(businessId, actorId, "einvoice.environment_changed");
    }

    @Override
    public List<Series> series(UUID businessId) {
        return jdbc(businessId).query("""
                SELECT s.id, s.branch_id, b.name, s.kind, s.series, s.last_number
                FROM einvoice_series s JOIN branch b ON b.id = s.branch_id
                ORDER BY b.is_main DESC, b.created_at, s.series
                """, (row, i) -> new Series(row.getObject("id", UUID.class), row.getObject("branch_id", UUID.class), row.getString("name"),
                ReceiptKind.valueOf(row.getString("kind")), row.getString("series"), row.getLong("last_number")));
    }

    @Override
    public void ensureSeries(UUID businessId) {
        var jdbc = jdbc(businessId);
        var branches = jdbc.queryForList("SELECT id FROM branch ORDER BY is_main DESC, created_at, id", UUID.class);
        // Each branch gets the next free sequence: branch 1 uses B001, F001, BC01 and FC01; branch 2, B002 and so on.
        for (var branchId : branches) {
            var has = jdbc.queryForObject("SELECT count(*) FROM einvoice_series WHERE branch_id = ?", Integer.class, branchId);
            if (has != null && has > 0) {
                continue;
            }
            for (var n = 1; n <= 99; n++) {
                var receipt = "B%03d".formatted(n);
                var invoice = "F%03d".formatted(n);
                var noteB = "BC%02d".formatted(n);
                var noteF = "FC%02d".formatted(n);
                var taken = jdbc.queryForObject("SELECT count(*) FROM einvoice_series WHERE series IN (?, ?, ?, ?)", Integer.class,
                        receipt, invoice, noteB, noteF);
                if (taken != null && taken == 0) {
                    jdbc.update("""
                            INSERT INTO einvoice_series (branch_id, kind, series) VALUES
                                (?, 'RECEIPT', ?), (?, 'INVOICE', ?), (?, 'CREDIT_NOTE', ?), (?, 'CREDIT_NOTE', ?)
                            """, branchId, receipt, branchId, invoice, branchId, noteB, branchId, noteF);
                    break;
                }
            }
        }
    }

    @Override
    public Optional<Taken> nextNumber(UUID businessId, UUID branchId, ReceiptKind kind, char letter) {
        // The row lock of UPDATE makes a second counter wait for this transaction; a rollback gives the number back.
        return jdbc(businessId).query("""
                UPDATE einvoice_series SET last_number = last_number + 1
                WHERE id = (SELECT id FROM einvoice_series WHERE branch_id = ? AND kind = ? AND left(series, 1) = ? ORDER BY series LIMIT 1)
                RETURNING series, last_number
                """, (row, i) -> new Taken(row.getString("series"), row.getLong("last_number")), branchId, kind.name(), String.valueOf(letter))
                .stream().findFirst();
    }

    @Override
    public Map<UUID, ProductTax> productTaxes(UUID businessId, Collection<UUID> productIds) {
        var result = new HashMap<UUID, ProductTax>();
        if (productIds.isEmpty()) {
            return result;
        }
        jdbc(businessId).query("""
                SELECT id, kind, unit, tax_treatment, tax_rate_bp, sunat_unit, plastic_bag FROM product WHERE id = ANY (?)
                """, (ResultSet row) -> {
            var unit = row.getString("sunat_unit");
            if (unit == null) {
                unit = "SERVICE".equals(row.getString("kind")) ? "ZZ" : switch (row.getString("unit")) {
                    case "KILOGRAM" -> "KGM";
                    case "LITER" -> "LTR";
                    case "METER" -> "MTR";
                    default -> "NIU";
                };
            }
            var id = row.getObject("id", UUID.class);
            result.put(id, new ProductTax(TaxTreatment.valueOf(row.getString("tax_treatment")), row.getObject("tax_rate_bp", Integer.class), unit, null,
                    row.getBoolean("plastic_bag")));
        }, (Object) productIds.toArray(UUID[]::new));
        return result;
    }

    @Override
    public void insert(UUID businessId, NewReceipt r) {
        jdbc(businessId).update("""
                INSERT INTO einvoice_receipt (id, kind, series, number, source_type, source_id, branch_id, corrects_id, issued_at, issue_day,
                    buyer_doc_type, buyer_doc_number, buyer_name, taxed_cents, exempt_cents, unaffected_cents, tax_cents, payable_cents,
                    digest, signed_xml, issued_by, bag_tax_cents, tax_rate_bp, credit_cents, credit_due)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, r.id(), r.kind().name(), r.series(), r.number(), r.sourceType(), r.sourceId(), r.branchId(), r.correctsId(),
                Timestamp.from(r.issuedAt()), Date.valueOf(r.issueDay()), r.buyerDocType(), r.buyerDocNumber(), r.buyerName(),
                r.taxedCents(), r.exemptCents(), r.unaffectedCents(), r.taxCents(), r.payableCents(), r.digest(), r.signedXml(), r.issuedBy(),
                r.bagTaxCents(), r.taxRateBasisPoints(), r.creditCents(), r.creditDue() == null ? null : Date.valueOf(r.creditDue()));
    }

    @Override
    public Optional<StoredReceipt> find(UUID businessId, UUID receiptId) {
        return jdbc(businessId).query("SELECT " + RECEIPT_COLUMNS + " FROM einvoice_receipt WHERE id = ?", JdbcEInvoiceStore::receipt, receiptId)
                .stream().findFirst();
    }

    @Override
    public Optional<StoredReceipt> findBySource(UUID businessId, UUID sourceId) {
        return jdbc(businessId).query("SELECT " + RECEIPT_COLUMNS + " FROM einvoice_receipt WHERE source_id = ? ORDER BY issued_at LIMIT 1",
                JdbcEInvoiceStore::receipt, sourceId).stream().findFirst();
    }

    private static StoredReceipt receipt(ResultSet row, int i) throws SQLException {
        return new StoredReceipt(row.getObject("id", UUID.class), ReceiptKind.valueOf(row.getString("kind")), row.getString("series"),
                row.getLong("number"), row.getObject("source_id", UUID.class), row.getObject("branch_id", UUID.class),
                row.getTimestamp("issued_at").toInstant(), row.getObject("issue_day", LocalDate.class), row.getString("buyer_doc_type"),
                row.getString("buyer_doc_number"), row.getString("buyer_name"), row.getLong("taxed_cents"), row.getLong("exempt_cents"),
                row.getLong("unaffected_cents"), row.getLong("tax_cents"), row.getLong("payable_cents"), row.getString("digest"),
                row.getString("status"), row.getString("response_code"), row.getString("response_note"), row.getLong("bag_tax_cents"),
                row.getObject("credit_cents", Long.class), row.getObject("credit_due", LocalDate.class));
    }

    private static final String PENDING_KIND = "einvoice";

    @Override
    public List<DueReceipt> claimDue(UUID businessId, Instant now, Duration lease, int limit) {
        return inTransaction(businessId, () -> jdbc(businessId).query("""
                WITH due AS (
                    SELECT id FROM einvoice_receipt
                    WHERE status = 'SIGNED' AND next_attempt_at <= ? AND (kind = 'INVOICE' OR (kind = 'CREDIT_NOTE' AND series LIKE 'F%%'))
                    ORDER BY next_attempt_at LIMIT ? FOR UPDATE SKIP LOCKED)
                UPDATE einvoice_receipt r SET next_attempt_at = ? FROM due WHERE r.id = due.id
                RETURNING r.id, r.kind, r.series, r.number, r.issue_day, r.signed_xml, r.attempts
                """.replace("%%", "%"), (row, i) -> new DueReceipt(row.getObject("id", UUID.class), ReceiptKind.valueOf(row.getString("kind")),
                row.getString("series"), row.getLong("number"), row.getObject("issue_day", LocalDate.class), row.getBytes("signed_xml"),
                row.getInt("attempts")), Timestamp.from(now), limit, Timestamp.from(now.plus(lease))));
    }

    @Override
    public void recordAnswer(UUID businessId, UUID receiptId, String status, String code, String note, byte[] cdr) {
        jdbc(businessId).update("""
                UPDATE einvoice_receipt SET status = ?, response_code = ?, response_note = ?, cdr = coalesce(?, cdr), attempts = attempts + 1
                WHERE id = ?
                """, status, code, limit(note), cdr, receiptId);
    }

    @Override
    public void retryLater(UUID businessId, UUID receiptId, int attempts, Instant nextAttempt, String note) {
        jdbc(businessId).update("UPDATE einvoice_receipt SET attempts = ?, next_attempt_at = ?, response_note = ? WHERE id = ? AND status = 'SIGNED'",
                attempts, Timestamp.from(nextAttempt), limit(note), receiptId);
    }

    @Override
    public boolean hasPendingWork(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("""
                SELECT EXISTS (SELECT 1 FROM einvoice_receipt WHERE status IN ('SIGNED', 'IN_SUMMARY', 'VOID_REQUESTED'))
                    OR EXISTS (SELECT 1 FROM einvoice_batch WHERE status IN ('SIGNED', 'SENT'))
                """, Boolean.class));
    }

    @Override
    public void notePendingWork(UUID businessId) {
        tenancy.notePendingWork(businessId, PENDING_KIND);
    }

    @Override
    public void clearPendingWork(UUID businessId) {
        tenancy.clearPendingWork(businessId, PENDING_KIND);
    }

    @Override
    public List<UUID> businessesWithPendingWork() {
        return tenancy.businessesWithPendingWork(PENDING_KIND);
    }

    @Override
    public void markTested(UUID businessId) {
        jdbc(businessId).update("UPDATE einvoice_credential SET tested_at = now()");
    }

    private static String limit(String note) {
        return note == null ? null : note.length() > 1000 ? note.substring(0, 1000) : note;
    }

    @Override
    public List<SummaryCandidate> summaryCandidates(UUID businessId, LocalDate before, int limit) {
        return jdbc(businessId).query("""
                SELECT r.id, r.kind, r.series, r.number, r.issue_day, r.buyer_doc_type, r.buyer_doc_number, r.taxed_cents, r.exempt_cents,
                       r.unaffected_cents, r.tax_cents, r.payable_cents, r.tax_rate_bp, r.bag_tax_cents, c.kind AS corrected_kind, c.series AS corrected_series, c.number AS corrected_number
                FROM einvoice_receipt r
                LEFT JOIN einvoice_receipt c ON c.id = r.corrects_id
                WHERE r.status = 'SIGNED' AND r.issue_day < ? AND left(r.series, 1) = 'B'
                  AND (r.kind <> 'CREDIT_NOTE' OR c.status IN ('ACCEPTED', 'OBSERVED'))
                ORDER BY r.issue_day, r.series, r.number
                LIMIT ?
                FOR UPDATE OF r SKIP LOCKED
                """, (row, i) -> new SummaryCandidate(row.getObject("id", UUID.class), ReceiptKind.valueOf(row.getString("kind")), row.getString("series"),
                row.getLong("number"), row.getObject("issue_day", LocalDate.class), row.getString("buyer_doc_type"),
                row.getString("buyer_doc_number"), row.getLong("taxed_cents"), row.getLong("exempt_cents"), row.getLong("unaffected_cents"),
                row.getLong("tax_cents"), row.getLong("payable_cents"),
                row.getString("corrected_kind") == null ? null : ReceiptKind.valueOf(row.getString("corrected_kind")), row.getString("corrected_series"),
                row.getObject("corrected_number", Long.class), Optional.ofNullable(row.getObject("tax_rate_bp", Integer.class)).orElse(0),
                row.getLong("bag_tax_cents")), Date.valueOf(before), limit);
    }

    @Override
    public int nextBatchSequence(UUID businessId, String kind, LocalDate generatedOn) {
        var next = jdbc(businessId).queryForObject(
                "SELECT coalesce(max(sequence), 0) + 1 FROM einvoice_batch WHERE kind = ? AND generated_on = ?", Integer.class, kind, Date.valueOf(generatedOn));
        return next == null ? 1 : next;
    }

    @Override
    public void insertBatch(UUID businessId, UUID batchId, String kind, LocalDate documentsDay, LocalDate generatedOn, int sequence,
                            byte[] signedXml, Collection<UUID> receiptIds) {
        var jdbc = jdbc(businessId);
        jdbc.update("""
                INSERT INTO einvoice_batch (id, kind, documents_day, generated_on, sequence, signed_xml) VALUES (?, ?, ?, ?, ?, ?)
                """, batchId, kind, Date.valueOf(documentsDay), Date.valueOf(generatedOn), sequence, signedXml);
        jdbc.update("UPDATE einvoice_receipt SET status = 'IN_SUMMARY', batch_id = ? WHERE id = ANY (?)", batchId, (Object) receiptIds.toArray(UUID[]::new));
    }

    @Override
    public List<DueBatch> claimDueBatches(UUID businessId, Instant now, Duration lease, int limit) {
        return inTransaction(businessId, () -> jdbc(businessId).query("""
                WITH due AS (
                    SELECT id FROM einvoice_batch WHERE status IN ('SIGNED', 'SENT') AND next_attempt_at <= ?
                    ORDER BY next_attempt_at LIMIT ? FOR UPDATE SKIP LOCKED)
                UPDATE einvoice_batch b SET next_attempt_at = ? FROM due WHERE b.id = due.id
                RETURNING b.id, b.kind, b.generated_on, b.sequence, b.status, b.ticket, b.signed_xml, b.attempts
                """, (row, i) -> new DueBatch(row.getObject("id", UUID.class), row.getString("kind"), row.getObject("generated_on", LocalDate.class),
                row.getInt("sequence"), row.getString("status"), row.getString("ticket"), row.getBytes("signed_xml"), row.getInt("attempts")),
                Timestamp.from(now), limit, Timestamp.from(now.plus(lease))));
    }

    @Override
    public void batchSent(UUID businessId, UUID batchId, String ticket, Instant nextAttempt) {
        jdbc(businessId).update("UPDATE einvoice_batch SET status = 'SENT', ticket = ?, next_attempt_at = ?, attempts = attempts + 1 WHERE id = ?",
                ticket, Timestamp.from(nextAttempt), batchId);
    }

    @Override
    public void batchRetry(UUID businessId, UUID batchId, int attempts, Instant nextAttempt, String note) {
        jdbc(businessId).update("UPDATE einvoice_batch SET attempts = ?, next_attempt_at = ?, response_note = ? WHERE id = ?",
                attempts, Timestamp.from(nextAttempt), limit(note), batchId);
    }

    @Override
    public void batchSettled(UUID businessId, UUID batchId, boolean accepted, String code, String note, byte[] cdr, int maxSummaryAttempts) {
        inTransaction(businessId, () -> {
            var jdbc = jdbc(businessId);
            jdbc.update("UPDATE einvoice_batch SET status = ?, response_code = ?, response_note = ?, cdr = ? WHERE id = ?",
                    accepted ? "ACCEPTED" : "REJECTED", code, limit(note), cdr, batchId);
            if (accepted) {
                jdbc.update("""
                        UPDATE einvoice_receipt SET status = CASE WHEN ? >= 4000 THEN 'OBSERVED' ELSE 'ACCEPTED' END, response_code = ?, response_note = ?
                        WHERE batch_id = ? AND status = 'IN_SUMMARY'
                        """, code == null || !code.matches("\\d{1,4}") ? 0 : Integer.parseInt(code), code, limit(note), batchId);
            } else {
                // A refused summary is tried again in the next one; a receipt refused too many times is given up on.
                jdbc.update("""
                        UPDATE einvoice_receipt SET status = CASE WHEN attempts + 1 >= ? THEN 'REJECTED' ELSE 'SIGNED' END,
                               attempts = attempts + 1, response_code = ?, response_note = ?
                        WHERE batch_id = ? AND status = 'IN_SUMMARY'
                        """, maxSummaryAttempts, code, limit(note), batchId);
            }
            return null;
        });
    }

    @Override
    public boolean claimDailyReview(UUID businessId, LocalDate today) {
        return jdbc(businessId).update("UPDATE einvoice_credential SET watched_on = ? WHERE watched_on IS DISTINCT FROM ?",
                Date.valueOf(today), Date.valueOf(today)) == 1;
    }

    @Override
    public int closeOrphanNotes(UUID businessId) {
        return jdbc(businessId).update("""
                UPDATE einvoice_receipt n SET status = 'REJECTED', response_note = 'No se envi\u00f3: SUNAT rechaz\u00f3 el comprobante que esta nota corrige.'
                FROM einvoice_receipt c
                WHERE n.corrects_id = c.id AND n.kind = 'CREDIT_NOTE' AND n.status = 'SIGNED' AND c.status = 'REJECTED'
                """);
    }

    @Override
    public int dueSoon(UUID businessId, LocalDate invoicesIssuedOnOrBefore, LocalDate receiptsIssuedOnOrBefore) {
        var count = jdbc(businessId).queryForObject("""
                SELECT count(*) FROM einvoice_receipt
                WHERE status IN ('SIGNED', 'IN_SUMMARY')
                  AND ((left(series, 1) = 'F' AND issue_day <= ?) OR (left(series, 1) = 'B' AND issue_day <= ?))
                """, Integer.class, Date.valueOf(invoicesIssuedOnOrBefore), Date.valueOf(receiptsIssuedOnOrBefore));
        return count == null ? 0 : count;
    }

    @Override
    public Optional<ProductTax> productTax(UUID businessId, UUID productId) {
        return Optional.ofNullable(productTaxes(businessId, List.of(productId)).get(productId));
    }

    @Override
    public void saveProductTax(UUID businessId, UUID productId, TaxTreatment treatment, Integer rateBasisPoints, boolean plasticBag, UUID actorId) {
        var jdbc = jdbc(businessId);
        jdbc.update("UPDATE product SET tax_treatment = ?, tax_rate_bp = ?, plastic_bag = ?, updated_at = now() WHERE id = ?",
                treatment.name(), rateBasisPoints, plasticBag, productId);
        audit.recordByUser(jdbc, actorId, "product.tax_changed", "product", productId.toString());
    }

    @Override
    public List<ReceiptRow> receiptsOfDay(UUID businessId, UUID branchId, LocalDate day) {
        return jdbc(businessId).query("""
                SELECT id, kind, series, number, issued_at, buyer_name, payable_cents, status, response_note, source_id
                FROM einvoice_receipt WHERE branch_id = ? AND issue_day = ? ORDER BY issued_at DESC LIMIT 1000
                """, (row, i) -> new ReceiptRow(row.getObject("id", UUID.class), ReceiptKind.valueOf(row.getString("kind")), row.getString("series"),
                row.getLong("number"), row.getTimestamp("issued_at").toInstant(), row.getString("buyer_name"), row.getLong("payable_cents"),
                row.getString("status"), row.getString("response_note"), row.getObject("source_id", UUID.class)), branchId, Date.valueOf(day));
    }

    @Override
    public Optional<ReceiptFiles> files(UUID businessId, UUID receiptId) {
        return jdbc(businessId).query("SELECT branch_id, kind, series, number, signed_xml, cdr FROM einvoice_receipt WHERE id = ?",
                (row, i) -> new ReceiptFiles(row.getObject("branch_id", UUID.class), ReceiptKind.valueOf(row.getString("kind")), row.getString("series"),
                        row.getLong("number"), row.getBytes("signed_xml"), row.getBytes("cdr")), receiptId).stream().findFirst();
    }
}
