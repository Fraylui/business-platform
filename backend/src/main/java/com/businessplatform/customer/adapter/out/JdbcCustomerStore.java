package com.businessplatform.customer.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.customer.application.port.CustomerStore;
import com.businessplatform.customer.domain.CustomerModels.CreditMovementType;
import com.businessplatform.customer.domain.CustomerModels.CreditMovementView;
import com.businessplatform.customer.domain.CustomerModels.CreditWalletPending;
import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerName;
import com.businessplatform.customer.domain.CustomerModels.CustomerRequirements;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import com.businessplatform.customer.domain.CustomerModels.DocumentType;
import com.businessplatform.customer.domain.CustomerModels.Requirement;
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
    private static final String TYPE_NAME = "(SELECT t.name FROM customer_type t WHERE t.id = c.customer_type_id) AS customer_type_name";

    private static final String BALANCE = """
            coalesce((SELECT sum(CASE WHEN m.type IN ('PAYMENT', 'RETURN') THEN -m.amount_cents ELSE m.amount_cents END)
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
                                          document_number, note, credit_limit_cents, address, customer_type_id, created_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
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
                                        document_type = ?, document_number = ?, note = ?, credit_limit_cents = ?, address = ?, customer_type_id = ?, version = version + 1, updated_at = now()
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
            draft.documentType() == null ? null : draft.documentType().name(), draft.documentNumber(), draft.note(), draft.creditLimitCents(), draft.address(), draft.customerTypeId(), last
        };
    }

    @Override
    public boolean lock(UUID businessId, UUID customerId) {
        return !jdbc(businessId).queryForList("SELECT id FROM customer WHERE id = ? FOR UPDATE", UUID.class, customerId).isEmpty();
    }

    @Override
    public Optional<CustomerDetail> find(UUID businessId, UUID customerId) {
        return jdbc(businessId).query(
                        "SELECT c.*, %s, %s FROM customer c WHERE c.id = ?".formatted(BALANCE, TYPE_NAME),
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
                                    row.getTimestamp("created_at").toInstant(),
                                    row.getString("address"),
                                    row.getObject("customer_type_id", UUID.class),
                                    row.getString("customer_type_name"));
                        },
                        customerId)
                .stream()
                .findFirst();
    }

    @Override
    public List<CustomerSummary> search(UUID businessId, String text, boolean owing, boolean largestDebtFirst, UUID customerTypeId, int limit) {
        var words = Arrays.stream(plain(text).split(" ")).filter(word -> !word.isEmpty()).toList();
        var values = new ArrayList<Object>();
        words.forEach(word -> values.add("%" + escape(word) + "%"));
        if (customerTypeId != null) {
            values.add(customerTypeId);
        }
        values.add(limit);
        var conditions = new ArrayList<String>(Collections.nCopies(words.size(), "c.search_text LIKE ? ESCAPE '\\'"));
        if (customerTypeId != null) {
            conditions.add("c.customer_type_id = ?");
        }
        var where = conditions.isEmpty() ? "TRUE" : String.join(" AND ", conditions);
        var byName = "lower(coalesce(c.trade_name, c.first_names, c.legal_name)), lower(coalesce(c.paternal_surname, '')), c.id";
        // Filtering or ordering by debt needs every balance; the plain search computes it only for the rows it returns.
        var sql = owing || largestDebtFirst
                ? """
                  SELECT * FROM (SELECT c.*, %s, %s FROM customer c WHERE %s) c
                  WHERE %s
                  ORDER BY %s
                  LIMIT ?
                  """.formatted(BALANCE, TYPE_NAME, where, owing ? "c.balance_cents > 0" : "TRUE", largestDebtFirst ? "c.balance_cents DESC, " + byName : byName)
                : "SELECT c.*, %s, %s FROM customer c WHERE %s ORDER BY %s LIMIT ?".formatted(BALANCE, TYPE_NAME, where, byName);
        return jdbc(businessId).query(
                sql,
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
                            row.getLong("balance_cents"),
                            row.getString("address"),
                            row.getObject("customer_type_id", UUID.class),
                            row.getString("customer_type_name"));
                },
                values.toArray());
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public long balance(UUID businessId, UUID customerId) {
        var balance = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(CASE WHEN type IN ('PAYMENT', 'RETURN') THEN -amount_cents ELSE amount_cents END), 0) FROM customer_credit_movement WHERE customer_id = ?",
                Long.class,
                customerId);
        return balance == null ? 0 : balance;
    }

    @Override
    public UUID insertMovement(UUID businessId, NewMovement movement) {
        return jdbc(businessId).queryForObject(
                """
                INSERT INTO customer_credit_movement (customer_id, type, amount_cents, sale_id, branch_id, method, note, recorded_by, wallet_confirmed,
                                                      reverses_id, sale_return_id)
                VALUES (?, ?, ?, ?::uuid, ?, ?, ?, ?, ?, ?::uuid, ?::uuid) RETURNING id
                """,
                UUID.class,
                movement.customerId(),
                movement.type().name(),
                movement.amountCents(),
                movement.saleId(),
                movement.branchId(),
                movement.method() == null ? null : movement.method().name(),
                movement.note(),
                movement.recordedBy(),
                movement.walletConfirmed(),
                movement.reversesId(),
                movement.saleReturnId());
    }

    @Override
    public List<CreditMovementView> movements(UUID businessId, UUID customerId) {
        return jdbc(businessId).query(
                """
                SELECT m.id, m.type, m.amount_cents, m.method, m.sale_id, s.number, m.note, m.recorded_at, staff.first_names, staff.paternal_surname,
                       m.wallet_confirmed OR coalesce(r.received, false) AS wallet_confirmed,
                       sum(CASE WHEN m.type IN ('PAYMENT', 'RETURN') THEN -m.amount_cents ELSE m.amount_cents END) OVER (ORDER BY m.recorded_at, m.id) AS balance_after
                FROM customer_credit_movement m
                LEFT JOIN sale s ON s.id = m.sale_id
                LEFT JOIN credit_wallet_review r ON r.movement_id = m.id
                LEFT JOIN staff_member staff ON staff.person_id = m.recorded_by
                WHERE m.customer_id = ?
                ORDER BY m.recorded_at, m.id
                """,
                (row, index) -> new CreditMovementView(
                        row.getObject("id", UUID.class),
                        CreditMovementType.valueOf(row.getString("type")),
                        row.getLong("amount_cents"),
                        row.getString("method") == null ? null : Method.valueOf(row.getString("method")),
                        row.getObject("sale_id", UUID.class),
                        row.getObject("number") == null ? null : "CI-%08d".formatted(row.getLong("number")),
                        row.getString("note"),
                        row.getTimestamp("recorded_at").toInstant(),
                        row.getString("first_names") == null ? null : row.getString("first_names") + " " + row.getString("paternal_surname"),
                        row.getLong("balance_after"),
                        row.getBoolean("wallet_confirmed")),
                customerId);
    }

    @Override
    public Optional<WaitingPayment> lockPayment(UUID businessId, UUID movementId) {
        return jdbc(businessId).query(
                        """
                        SELECT m.id, m.customer_id, m.branch_id, m.amount_cents,
                               m.type = 'PAYMENT' AND NOT m.wallet_confirmed AND NOT EXISTS (SELECT 1 FROM credit_wallet_review r WHERE r.movement_id = m.id) AS waiting
                        FROM customer_credit_movement m
                        WHERE m.id = ? AND m.type = 'PAYMENT'
                        FOR UPDATE
                        """,
                        (row, index) -> new WaitingPayment(
                                row.getObject("id", UUID.class),
                                row.getObject("customer_id", UUID.class),
                                row.getObject("branch_id", UUID.class),
                                row.getLong("amount_cents"),
                                row.getBoolean("waiting")),
                        movementId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean insertWalletReview(UUID businessId, UUID movementId, boolean received, String note, UUID reviewedBy) {
        return jdbc(businessId).update(
                "INSERT INTO credit_wallet_review (movement_id, received, note, reviewed_by) VALUES (?, ?, ?, ?) ON CONFLICT (movement_id) DO NOTHING",
                movementId, received, note, reviewedBy) == 1;
    }

    @Override
    public List<CreditWalletPending> walletsPending(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT m.id, m.customer_id, m.method, m.amount_cents, m.recorded_at, staff.first_names, staff.paternal_surname,
                       coalesce(c.trade_name, c.legal_name,
                                c.first_names || coalesce(' ' || c.paternal_surname, '') || coalesce(' ' || c.maternal_surname, '')) AS customer_name
                FROM customer_credit_movement m
                JOIN customer c ON c.id = m.customer_id
                LEFT JOIN credit_wallet_review r ON r.movement_id = m.id
                LEFT JOIN staff_member staff ON staff.person_id = m.recorded_by
                WHERE m.branch_id = ? AND m.type = 'PAYMENT' AND NOT m.wallet_confirmed AND r.movement_id IS NULL
                ORDER BY m.recorded_at
                LIMIT 200
                """,
                (row, index) -> new CreditWalletPending(
                        row.getObject("id", UUID.class),
                        row.getObject("customer_id", UUID.class),
                        row.getString("customer_name"),
                        Method.valueOf(row.getString("method")),
                        row.getLong("amount_cents"),
                        row.getTimestamp("recorded_at").toInstant(),
                        row.getString("first_names") == null ? null : row.getString("first_names") + " " + row.getString("paternal_surname")),
                branchId);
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

    @Override
    public CustomerRequirements requirements(UUID businessId) {
        return jdbc(businessId).queryForObject("SELECT phone, document, address FROM customer_requirement",
                (row, i) -> new CustomerRequirements(Requirement.valueOf(row.getString("phone")), Requirement.valueOf(row.getString("document")),
                        Requirement.valueOf(row.getString("address"))));
    }

    @Override
    public void saveRequirements(UUID businessId, CustomerRequirements requirements, UUID actorId) {
        var jdbc = jdbc(businessId);
        jdbc.update("UPDATE customer_requirement SET phone = ?, document = ?, address = ?, updated_by = ?, updated_at = now()",
                requirements.phone().name(), requirements.document().name(), requirements.address().name(), actorId);
        audit.recordByUser(jdbc, actorId, "customer.requirements_changed", "business", businessId.toString());
    }
}
