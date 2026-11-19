package com.businessplatform.customer.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.customer.application.port.CustomerStore;
import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerName;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import com.businessplatform.customer.domain.CustomerModels.DocumentType;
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
class JdbcCustomerStore implements CustomerStore {

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final String BALANCE = """
            coalesce((SELECT sum(CASE WHEN m.type = 'CHARGE' THEN m.amount_cents ELSE -m.amount_cents END)
                      FROM customer_credit_movement m WHERE m.customer_id = c.id), 0) AS balance_cents
            """;

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcCustomerStore(TenancyService tenancy, AuditLog audit) {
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
    public Optional<UUID> insert(UUID businessId, CustomerDraft draft, UUID createdBy) {
        try {
            return Optional.ofNullable(jdbc(businessId).queryForObject(
                    """
                    INSERT INTO customer (kind, first_names, paternal_surname, maternal_surname, legal_name, trade_name, phone, document_type,
                                          document_number, note, credit_limit_cents, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """,
                    UUID.class,
                    values(draft, createdBy)));
        } catch (DuplicateKeyException exception) {
            return Optional.empty();
        }
    }

    @Override
    public boolean update(UUID businessId, UUID customerId, CustomerDraft draft) {
        try {
            jdbc(businessId).update(
                    """
                    UPDATE customer SET kind = ?, first_names = ?, paternal_surname = ?, maternal_surname = ?, legal_name = ?, trade_name = ?, phone = ?,
                                        document_type = ?, document_number = ?, note = ?, credit_limit_cents = ?, version = version + 1, updated_at = now()
                    WHERE id = ?
                    """,
                    values(draft, customerId));
            return true;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    /** The last value is the creator on insert and the customer on update; both statements end with it. */
    private static Object[] values(CustomerDraft draft, UUID last) {
        var name = draft.name();
        return new Object[] {
            draft.kind().name(), name.firstNames(), name.paternalSurname(), name.maternalSurname(), name.legalName(), name.tradeName(), draft.phone(),
            draft.documentType() == null ? null : draft.documentType().name(), draft.documentNumber(), draft.note(), draft.creditLimitCents(), last
        };
    }

    @Override
    public boolean lock(UUID businessId, UUID customerId) {
        return !jdbc(businessId).queryForList("SELECT id FROM customer WHERE id = ? FOR UPDATE", UUID.class, customerId).isEmpty();
    }

    @Override
    public Optional<CustomerDetail> find(UUID businessId, UUID customerId) {
        return jdbc(businessId).query(
                        "SELECT c.*, %s FROM customer c WHERE c.id = ?".formatted(BALANCE),
                        (row, index) -> {
                            var name = nameOf(row);
                            return new CustomerDetail(
                                    row.getObject("id", UUID.class),
                                    row.getInt("version"),
                                    CustomerKind.valueOf(row.getString("kind")),
                                    name,
                                    name.display(),
                                    row.getString("phone"),
                                    documentType(row),
                                    row.getString("document_number"),
                                    row.getString("note"),
                                    row.getObject("credit_limit_cents", Long.class),
                                    row.getLong("balance_cents"),
                                    row.getTimestamp("created_at").toInstant());
                        },
                        customerId)
                .stream()
                .findFirst();
    }

    @Override
    public List<CustomerSummary> search(UUID businessId, String text, int limit) {
        var words = Arrays.stream(plain(text).split(" ")).filter(word -> !word.isEmpty()).toList();
        var values = new ArrayList<Object>();
        words.forEach(word -> values.add("%" + escape(word) + "%"));
        values.add(limit);
        var where = words.isEmpty() ? "TRUE" : String.join(" AND ", Collections.nCopies(words.size(), "c.search_text LIKE ? ESCAPE '\\'"));
        return jdbc(businessId).query(
                """
                SELECT c.*, %s FROM customer c
                WHERE %s
                ORDER BY lower(coalesce(c.trade_name, c.first_names, c.legal_name)), lower(coalesce(c.paternal_surname, '')), c.id
                LIMIT ?
                """.formatted(BALANCE, where),
                (row, index) -> {
                    var name = nameOf(row);
                    return new CustomerSummary(
                            row.getObject("id", UUID.class),
                            CustomerKind.valueOf(row.getString("kind")),
                            name,
                            name.display(),
                            row.getString("phone"),
                            documentType(row),
                            row.getString("document_number"),
                            row.getObject("credit_limit_cents", Long.class),
                            row.getLong("balance_cents"));
                },
                values.toArray());
    }

    @Override
    public void recordEvent(UUID businessId, UUID actorId, String action, UUID customerId) {
        audit.recordByUser(jdbc(businessId), actorId, action, "customer", customerId.toString());
    }

    private static CustomerName nameOf(ResultSet row) throws SQLException {
        return new CustomerName(
                row.getString("first_names"), row.getString("paternal_surname"), row.getString("maternal_surname"), row.getString("legal_name"),
                row.getString("trade_name"));
    }

    private static DocumentType documentType(ResultSet row) throws SQLException {
        var type = row.getString("document_type");
        return type == null ? null : DocumentType.valueOf(type);
    }

    /** Same shape as the stored search text: no accents, no capitals, single spaces. */
    private static String plain(String text) {
        var lower = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return ACCENTS.matcher(lower).replaceAll("").replace('ñ', 'n').strip().replaceAll("\\s+", " ");
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
