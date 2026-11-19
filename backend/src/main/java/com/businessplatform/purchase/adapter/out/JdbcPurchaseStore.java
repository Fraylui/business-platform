package com.businessplatform.purchase.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.PartyFields.DocumentKind;
import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.purchase.application.port.PurchaseStore;
import com.businessplatform.purchase.domain.PurchaseModels.DocumentType;
import com.businessplatform.purchase.domain.PurchaseModels.Payable;
import com.businessplatform.purchase.domain.PurchaseModels.PurchasePaymentDraft;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseDetail;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseLineView;
import com.businessplatform.purchase.domain.PurchaseModels.PurchasePaymentView;
import com.businessplatform.purchase.domain.PurchaseModels.PurchaseSummary;
import com.businessplatform.purchase.domain.PurchaseRules;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDetail;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierKind;
import com.businessplatform.purchase.domain.SupplierModels.SupplierName;
import com.businessplatform.purchase.domain.SupplierModels.SupplierSummary;
import com.businessplatform.tenancy.TenancyService;
import java.sql.ResultSet;
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPurchaseStore implements PurchaseStore {

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    /** What is still owed to the supplier: every purchase minus every payment. */
    private static final String OWED = """
            coalesce((SELECT sum(p.total_cents) FROM purchase p WHERE p.supplier_id = s.id), 0)
            - coalesce((SELECT sum(pp.amount_cents) FROM purchase_payment pp JOIN purchase p ON p.id = pp.purchase_id WHERE p.supplier_id = s.id), 0)
            AS owed_cents""";
    private static final String PAID = "coalesce((SELECT sum(pp.amount_cents) FROM purchase_payment pp WHERE pp.purchase_id = p.id), 0)";
    private static final String SUPPLIER_NAME = """
            CASE WHEN s.id IS NULL THEN NULL
                 WHEN s.legal_name IS NOT NULL THEN coalesce(s.trade_name || ' (' || s.legal_name || ')', s.legal_name)
                 ELSE s.first_names || coalesce(' ' || s.paternal_surname, '') || coalesce(' ' || s.maternal_surname, '') END""";

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcPurchaseStore(TenancyService tenancy, AuditLog audit) {
        this.tenancy = tenancy;
        this.audit = audit;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public Optional<UUID> insertSupplier(UUID businessId, SupplierDraft draft, UUID createdBy) {
        try {
            return Optional.ofNullable(jdbc(businessId).queryForObject(
                    """
                    INSERT INTO supplier (kind, first_names, paternal_surname, maternal_surname, legal_name, trade_name, phone, document_type,
                                          document_number, credit_days, note, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """,
                    UUID.class,
                    values(draft, createdBy)));
        } catch (DuplicateKeyException exception) {
            return Optional.empty();
        }
    }

    @Override
    public boolean updateSupplier(UUID businessId, UUID supplierId, SupplierDraft draft) {
        try {
            jdbc(businessId).update(
                    """
                    UPDATE supplier SET kind = ?, first_names = ?, paternal_surname = ?, maternal_surname = ?, legal_name = ?, trade_name = ?, phone = ?,
                                        document_type = ?, document_number = ?, credit_days = ?, note = ?, version = version + 1, updated_at = now()
                    WHERE id = ?
                    """,
                    values(draft, supplierId));
            return true;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    /** The last value is the creator on insert and the supplier on update; both statements end with it. */
    private static Object[] values(SupplierDraft draft, UUID last) {
        var name = draft.name();
        return new Object[] {
            draft.kind().name(), name.firstNames(), name.paternalSurname(), name.maternalSurname(), name.legalName(), name.tradeName(), draft.phone(),
            draft.documentType() == null ? null : draft.documentType().name(), draft.documentNumber(), draft.creditDays(), draft.note(), last
        };
    }

    @Override
    public boolean lockSupplier(UUID businessId, UUID supplierId) {
        return !jdbc(businessId).queryForList("SELECT id FROM supplier WHERE id = ? FOR UPDATE", UUID.class, supplierId).isEmpty();
    }

    @Override
    public Optional<SupplierDetail> findSupplier(UUID businessId, UUID supplierId) {
        return jdbc(businessId).query(
                        "SELECT s.*, %s FROM supplier s WHERE s.id = ?".formatted(OWED),
                        (row, index) -> {
                            var name = nameOf(row);
                            return new SupplierDetail(
                                    row.getObject("id", UUID.class),
                                    row.getInt("version"),
                                    SupplierKind.valueOf(row.getString("kind")),
                                    name,
                                    name.display(),
                                    row.getString("phone"),
                                    documentKind(row),
                                    row.getString("document_number"),
                                    row.getObject("credit_days", Integer.class),
                                    row.getString("note"),
                                    row.getLong("owed_cents"),
                                    row.getTimestamp("created_at").toInstant());
                        },
                        supplierId)
                .stream()
                .findFirst();
    }

    @Override
    public List<SupplierSummary> searchSuppliers(UUID businessId, String text, int limit) {
        var words = Arrays.stream(plain(text).split(" ")).filter(word -> !word.isEmpty()).toList();
        var values = new ArrayList<Object>();
        words.forEach(word -> values.add("%" + escape(word) + "%"));
        values.add(limit);
        var where = words.isEmpty() ? "TRUE" : String.join(" AND ", Collections.nCopies(words.size(), "s.search_text LIKE ? ESCAPE '\\'"));
        return jdbc(businessId).query(
                """
                SELECT s.*, %s FROM supplier s
                WHERE %s
                ORDER BY lower(coalesce(s.trade_name, s.first_names, s.legal_name)), lower(coalesce(s.paternal_surname, '')), s.id
                LIMIT ?
                """.formatted(OWED, where),
                (row, index) -> {
                    var name = nameOf(row);
                    return new SupplierSummary(
                            row.getObject("id", UUID.class),
                            SupplierKind.valueOf(row.getString("kind")),
                            name,
                            name.display(),
                            row.getString("phone"),
                            documentKind(row),
                            row.getString("document_number"),
                            row.getObject("credit_days", Integer.class),
                            row.getLong("owed_cents"));
                },
                values.toArray());
    }

    @Override
    public boolean usesTaxCredit(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT uses_tax_credit FROM purchase_setting", Boolean.class));
    }

    @Override
    public void changeSettings(UUID businessId, boolean usesTaxCredit) {
        jdbc(businessId).update("UPDATE purchase_setting SET uses_tax_credit = ?", usesTaxCredit);
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public long nextNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE purchase_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The purchase counter is missing");
        }
        return number;
    }

    @Override
    public boolean insertPurchase(UUID businessId, NewPurchase purchase) {
        var document = purchase.document();
        try {
            jdbc(businessId).update(
                    """
                    INSERT INTO purchase (id, number, supplier_id, branch_id, purchased_on, document_type, document_series, document_number, total_cents,
                                          tax_cents, due_on, note, recorded_by)
                    VALUES (?, ?, ?::uuid, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    purchase.id(), purchase.number(), purchase.supplierId(), purchase.branchId(), Date.valueOf(purchase.purchasedOn()),
                    document == null ? null : document.type().name(), document == null ? null : document.series(), document == null ? null : document.number(),
                    purchase.totalCents(), purchase.taxCents(), purchase.dueOn() == null ? null : Date.valueOf(purchase.dueOn()), purchase.note(),
                    purchase.recordedBy());
            return true;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    @Override
    public void insertLine(UUID businessId, UUID purchaseId, int position, NewLine line) {
        jdbc(businessId).update(
                """
                INSERT INTO purchase_line (purchase_id, position, product_id, variant_id, presentation_id, product_name, presentation_name, quantity,
                                           base_quantity, total_cents, cost_cents)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                purchaseId, position, line.productId(), line.variantId(), line.presentationId(), line.productName(), line.presentationName(), line.quantity(),
                line.baseQuantity(), line.totalCents(), line.costCents());
    }

    @Override
    public UUID insertPayment(UUID businessId, UUID purchaseId, UUID branchId, PurchasePaymentDraft payment, UUID recordedBy) {
        return jdbc(businessId).queryForObject(
                """
                INSERT INTO purchase_payment (purchase_id, amount_cents, method, from_register, branch_id, note, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """,
                UUID.class,
                purchaseId, payment.amountCents(), payment.method().name(), payment.fromRegister(), branchId, payment.note(), recordedBy);
    }

    @Override
    public Optional<Owed> lockPurchase(UUID businessId, UUID purchaseId) {
        var jdbc = jdbc(businessId);
        var locked = jdbc.queryForList("SELECT id FROM purchase WHERE id = ? FOR UPDATE", UUID.class, purchaseId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        return jdbc.query(
                        "SELECT p.id, p.branch_id, p.total_cents, %s AS paid_cents FROM purchase p WHERE p.id = ?".formatted(PAID),
                        (row, index) -> new Owed(
                                row.getObject("id", UUID.class), row.getObject("branch_id", UUID.class), row.getLong("total_cents"), row.getLong("paid_cents")),
                        purchaseId)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<PurchaseDetail> findPurchase(UUID businessId, UUID purchaseId) {
        var jdbc = jdbc(businessId);
        var lines = jdbc.query(
                """
                SELECT id, product_id, product_name, presentation_name, quantity, base_quantity, total_cents, cost_cents
                FROM purchase_line WHERE purchase_id = ? ORDER BY position
                """,
                (row, index) -> new PurchaseLineView(
                        row.getObject("id", UUID.class), row.getObject("product_id", UUID.class), row.getString("product_name"),
                        row.getString("presentation_name"), row.getLong("quantity"), row.getLong("base_quantity"), row.getLong("total_cents"),
                        row.getLong("cost_cents")),
                purchaseId);
        var payments = jdbc.query(
                """
                SELECT pp.id, pp.method, pp.amount_cents, pp.from_register, pp.note, pp.paid_at, staff.first_names, staff.paternal_surname
                FROM purchase_payment pp LEFT JOIN staff_member staff ON staff.person_id = pp.recorded_by
                WHERE pp.purchase_id = ? ORDER BY pp.paid_at, pp.id
                """,
                (row, index) -> new PurchasePaymentView(
                        row.getObject("id", UUID.class), Method.valueOf(row.getString("method")), row.getLong("amount_cents"), row.getBoolean("from_register"),
                        row.getString("note"), row.getTimestamp("paid_at").toInstant(), fullName(row.getString("first_names"), row.getString("paternal_surname"))),
                purchaseId);
        return jdbc.query(
                        """
                        SELECT p.*, %s AS paid_cents, %s AS supplier_name, staff.first_names, staff.paternal_surname
                        FROM purchase p
                        LEFT JOIN supplier s ON s.id = p.supplier_id
                        LEFT JOIN staff_member staff ON staff.person_id = p.recorded_by
                        WHERE p.id = ?
                        """.formatted(PAID, SUPPLIER_NAME),
                        (row, index) -> {
                            var total = row.getLong("total_cents");
                            var paid = row.getLong("paid_cents");
                            var type = row.getString("document_type");
                            return new PurchaseDetail(
                                    row.getObject("id", UUID.class),
                                    PurchaseRules.code(row.getLong("number")),
                                    row.getObject("branch_id", UUID.class),
                                    row.getObject("supplier_id", UUID.class),
                                    row.getString("supplier_name"),
                                    row.getObject("purchased_on", LocalDate.class),
                                    type == null ? null : DocumentType.valueOf(type),
                                    row.getString("document_series"),
                                    row.getString("document_number"),
                                    type == null,
                                    total,
                                    row.getLong("tax_cents"),
                                    paid,
                                    total - paid,
                                    row.getObject("due_on", LocalDate.class),
                                    row.getString("note"),
                                    row.getTimestamp("recorded_at").toInstant(),
                                    fullName(row.getString("first_names"), row.getString("paternal_surname")),
                                    lines,
                                    payments);
                        },
                        purchaseId)
                .stream()
                .findFirst();
    }

    @Override
    public List<PurchaseSummary> branchPurchases(UUID businessId, UUID branchId, int limit) {
        return jdbc(businessId).query(
                """
                SELECT p.id, p.number, p.purchased_on, p.document_type, p.total_cents, p.due_on, %s AS paid_cents, %s AS supplier_name
                FROM purchase p LEFT JOIN supplier s ON s.id = p.supplier_id
                WHERE p.branch_id = ?
                ORDER BY p.purchased_on DESC, p.number DESC
                LIMIT ?
                """.formatted(PAID, SUPPLIER_NAME),
                (row, index) -> new PurchaseSummary(
                        row.getObject("id", UUID.class),
                        PurchaseRules.code(row.getLong("number")),
                        row.getString("supplier_name"),
                        row.getObject("purchased_on", LocalDate.class),
                        row.getString("document_type") == null,
                        row.getLong("total_cents"),
                        row.getLong("total_cents") - row.getLong("paid_cents"),
                        row.getObject("due_on", LocalDate.class)),
                branchId,
                limit);
    }

    @Override
    public List<Payable> payables(UUID businessId, LocalDate today) {
        return jdbc(businessId).query(
                """
                SELECT * FROM (
                    SELECT p.id, p.number, p.branch_id, p.supplier_id, p.purchased_on, p.due_on, p.total_cents, %s AS paid_cents, %s AS supplier_name
                    FROM purchase p LEFT JOIN supplier s ON s.id = p.supplier_id
                ) owed
                WHERE total_cents > paid_cents
                ORDER BY due_on NULLS LAST, number
                LIMIT 500
                """.formatted(PAID, SUPPLIER_NAME),
                (row, index) -> {
                    var due = row.getObject("due_on", LocalDate.class);
                    var days = due == null ? 0 : ChronoUnit.DAYS.between(today, due);
                    return new Payable(
                            row.getObject("id", UUID.class),
                            PurchaseRules.code(row.getLong("number")),
                            row.getObject("branch_id", UUID.class),
                            row.getObject("supplier_id", UUID.class),
                            row.getString("supplier_name"),
                            row.getObject("purchased_on", LocalDate.class),
                            due,
                            row.getLong("total_cents"),
                            row.getLong("total_cents") - row.getLong("paid_cents"),
                            due != null && days < 0,
                            days);
                });
    }

    private static String fullName(String firstNames, String surname) {
        return firstNames == null ? null : firstNames + " " + surname;
    }

    @Override
    public void recordEvent(UUID businessId, UUID actorId, String action, String targetType, UUID targetId) {
        audit.recordByUser(jdbc(businessId), actorId, action, targetType, targetId.toString());
    }

    private static SupplierName nameOf(ResultSet row) throws SQLException {
        return new SupplierName(
                row.getString("first_names"), row.getString("paternal_surname"), row.getString("maternal_surname"), row.getString("legal_name"),
                row.getString("trade_name"));
    }

    private static DocumentKind documentKind(ResultSet row) throws SQLException {
        var type = row.getString("document_type");
        return type == null ? null : DocumentKind.valueOf(type);
    }

    /** Same shape as the stored search text: no accents, no capitals, single spaces. */
    private static String plain(String text) {
        var lower = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return ACCENTS.matcher(lower).replaceAll("").strip().replaceAll("\\s+", " ");
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
