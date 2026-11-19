package com.businessplatform.purchase.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.PartyFields.DocumentKind;
import com.businessplatform.purchase.application.port.PurchaseStore;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDetail;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierKind;
import com.businessplatform.purchase.domain.SupplierModels.SupplierName;
import com.businessplatform.purchase.domain.SupplierModels.SupplierSummary;
import com.businessplatform.tenancy.TenancyService;
import java.sql.ResultSet;
import java.sql.SQLException;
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
    /** What is still owed to the supplier. Purchases and payments arrive in the next delivery. */
    private static final String OWED = "0::bigint AS owed_cents";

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
