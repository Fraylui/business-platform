package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.WorkOrderStore;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.sales.domain.WorkOrderModels.ApprovalMethod;
import com.businessplatform.sales.domain.WorkOrderModels.ItemDecision;
import com.businessplatform.sales.domain.WorkOrderModels.ReceivedItem;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderItemView;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderRow;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderSettings;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderStatus;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderStep;
import com.businessplatform.sales.domain.WorkOrderModels.WorkOrderView;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWorkOrderStore implements WorkOrderStore {

    /** Where an order stands: its newest step, or else whether anything was offered yet. */
    private static final String STATUS = """
            coalesce((SELECT s.status FROM work_order_status s WHERE s.work_order_id = o.id ORDER BY s.recorded_at DESC, s.id DESC LIMIT 1),
                     CASE WHEN EXISTS (SELECT 1 FROM work_order_item i WHERE i.work_order_id = o.id) THEN 'QUOTED' ELSE 'RECEIVED' END)""";

    private static final String APPROVED = """
            coalesce((SELECT sum(i.total_cents) FROM work_order_item i JOIN work_order_decision d ON d.item_id = i.id
                      WHERE i.work_order_id = o.id AND d.decision = 'APPROVED'), 0)""";

    private static final String PENDING = """
            (SELECT count(*) FROM work_order_item i WHERE i.work_order_id = o.id AND NOT EXISTS (SELECT 1 FROM work_order_decision d WHERE d.item_id = i.id))""";

    private final TenancyService tenancy;

    JdbcWorkOrderStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public boolean enabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'WORK_ORDERS')", Boolean.class));
    }

    @Override
    public WorkOrderSettings settings(UUID businessId) {
        return jdbc(businessId).queryForObject("SELECT require_signature FROM work_order_setting", (row, index) -> new WorkOrderSettings(row.getBoolean(1)));
    }

    @Override
    public void saveSettings(UUID businessId, WorkOrderSettings settings) {
        jdbc(businessId).update("UPDATE work_order_setting SET require_signature = ?", settings.requireSignature());
    }

    @Override
    public long nextNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE work_order_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The work order counter is missing");
        }
        return number;
    }

    @Override
    public void insert(UUID businessId, NewWorkOrder order) {
        var item = order.item();
        jdbc(businessId).update(
                """
                INSERT INTO work_order (id, number, branch_id, first_names, paternal_surname, maternal_surname, phone, item_description, plate, brand, model,
                                        mileage, serial, condition, accessories, problem, promised_on, received_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                order.id(), order.number(), order.branchId(), order.firstNames(), order.paternalSurname(), order.maternalSurname(), order.phone(),
                item.description(), item.plate(), item.brand(), item.model(), item.mileage(), item.serial(), item.condition(), item.accessories(),
                order.problem(), order.promisedOn() == null ? null : Date.valueOf(order.promisedOn()), order.receivedBy());
    }

    @Override
    public void insertItems(UUID businessId, UUID orderId, List<NewItem> items, UUID addedBy) {
        var jdbc = jdbc(businessId);
        var next = jdbc.queryForObject("SELECT coalesce(max(position) + 1, 0) FROM work_order_item WHERE work_order_id = ?", Integer.class, orderId);
        var position = next == null ? 0 : next;
        for (var item : items) {
            jdbc.update(
                    """
                    INSERT INTO work_order_item (id, work_order_id, position, product_id, variant_id, presentation_id, product_name, variant_name, presentation_name,
                                                 quantity, list_price_cents, unit_price_cents, total_cents, attended_by, added_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::uuid, ?)
                    """,
                    item.id(), orderId, position++, item.productId(), item.variantId(), item.presentationId(), item.productName(), item.variantName(),
                    item.presentationName(), item.quantity(), item.listPriceCents(), item.unitPriceCents(), item.totalCents(), item.attendedBy(), addedBy);
            for (var serial : item.serials()) {
                jdbc.update("INSERT INTO work_order_item_serial (item_id, serial) VALUES (?, ?)", item.id(), serial);
            }
        }
    }

    @Override
    public void insertDecision(UUID businessId, UUID itemId, ItemDecision decision, ApprovalMethod method, String note, UUID decidedBy) {
        jdbc(businessId).update(
                "INSERT INTO work_order_decision (item_id, decision, method, note, decided_by) VALUES (?, ?, ?, ?, ?)",
                itemId, decision.name(), method.name(), note, decidedBy);
    }

    @Override
    public void insertStatus(UUID businessId, UUID orderId, WorkOrderStatus status, String note, UUID saleId, UUID recordedBy) {
        jdbc(businessId).update(
                "INSERT INTO work_order_status (work_order_id, status, note, sale_id, recorded_by) VALUES (?, ?, ?, ?::uuid, ?)",
                orderId, status.name(), note, saleId, recordedBy);
    }

    @Override
    public Optional<Locked> lock(UUID businessId, UUID orderId) {
        var jdbc = jdbc(businessId);
        if (jdbc.queryForList("SELECT id FROM work_order WHERE id = ? FOR UPDATE", UUID.class, orderId).isEmpty()) {
            return Optional.empty();
        }
        return jdbc.query(
                        "SELECT o.id, o.branch_id, " + STATUS + " AS status FROM work_order o WHERE o.id = ?",
                        (row, index) -> new Locked(row.getObject("id", UUID.class), row.getObject("branch_id", UUID.class), WorkOrderStatus.valueOf(row.getString("status"))),
                        orderId)
                .stream()
                .findFirst();
    }

    @Override
    public List<Held> items(UUID businessId, UUID orderId) {
        var jdbc = jdbc(businessId);
        var serials = serialsOf(jdbc, orderId);
        return jdbc.query(
                """
                SELECT i.id, i.product_id, i.variant_id, i.presentation_id, i.quantity, i.list_price_cents, i.unit_price_cents, i.attended_by, d.decision
                FROM work_order_item i LEFT JOIN work_order_decision d ON d.item_id = i.id
                WHERE i.work_order_id = ? ORDER BY i.position
                """,
                (row, index) -> {
                    var id = row.getObject("id", UUID.class);
                    var decision = row.getString("decision");
                    return new Held(
                            id, row.getObject("product_id", UUID.class), row.getObject("variant_id", UUID.class), row.getObject("presentation_id", UUID.class),
                            row.getLong("quantity"), row.getLong("list_price_cents"), row.getLong("unit_price_cents"), row.getObject("attended_by", UUID.class),
                            serials.getOrDefault(id, List.of()), decision == null ? ItemDecision.PENDING : ItemDecision.valueOf(decision));
                },
                orderId);
    }

    @Override
    public Optional<WorkOrderView> find(UUID businessId, UUID orderId) {
        var jdbc = jdbc(businessId);
        var serials = serialsOf(jdbc, orderId);
        var items = jdbc.query(
                """
                SELECT i.*, d.decision, d.method, d.note AS decision_note, d.decided_at,
                       att.first_names AS att_first, att.paternal_surname AS att_surname, dec.first_names AS dec_first, dec.paternal_surname AS dec_surname
                FROM work_order_item i
                LEFT JOIN work_order_decision d ON d.item_id = i.id
                LEFT JOIN staff_member att ON att.person_id = i.attended_by
                LEFT JOIN staff_member dec ON dec.person_id = d.decided_by
                WHERE i.work_order_id = ? ORDER BY i.position
                """,
                (row, index) -> {
                    var id = row.getObject("id", UUID.class);
                    var decision = row.getString("decision");
                    var method = row.getString("method");
                    var decidedAt = row.getTimestamp("decided_at");
                    return new WorkOrderItemView(
                            id, row.getString("product_name"), row.getString("variant_name"), row.getString("presentation_name"), row.getLong("quantity"),
                            row.getLong("list_price_cents"), row.getLong("unit_price_cents"), row.getLong("total_cents"), row.getObject("attended_by", UUID.class),
                            joined(row.getString("att_first"), row.getString("att_surname"), null), serials.getOrDefault(id, List.of()),
                            decision == null ? ItemDecision.PENDING : ItemDecision.valueOf(decision), method == null ? null : ApprovalMethod.valueOf(method),
                            row.getString("decision_note"), decidedAt == null ? null : decidedAt.toInstant(),
                            joined(row.getString("dec_first"), row.getString("dec_surname"), null));
                },
                orderId);
        var steps = jdbc.query(
                """
                SELECT s.status, s.note, s.recorded_at, staff.first_names, staff.paternal_surname
                FROM work_order_status s LEFT JOIN staff_member staff ON staff.person_id = s.recorded_by
                WHERE s.work_order_id = ? ORDER BY s.recorded_at, s.id
                """,
                (row, index) -> new WorkOrderStep(
                        WorkOrderStatus.valueOf(row.getString("status")), row.getString("note"), row.getTimestamp("recorded_at").toInstant(),
                        joined(row.getString("first_names"), row.getString("paternal_surname"), null)),
                orderId);
        return jdbc.query(
                        """
                        SELECT o.*, %s AS status, staff.first_names AS staff_first, staff.paternal_surname AS staff_surname,
                               (SELECT s.sale_id FROM work_order_status s WHERE s.work_order_id = o.id AND s.status = 'DELIVERED') AS sale_id,
                               (SELECT sa.number FROM work_order_status s JOIN sale sa ON sa.id = s.sale_id WHERE s.work_order_id = o.id) AS sale_number
                        FROM work_order o LEFT JOIN staff_member staff ON staff.person_id = o.received_by
                        WHERE o.id = ?
                        """.formatted(STATUS),
                        (row, index) -> {
                            var promised = row.getDate("promised_on");
                            var saleNumber = row.getObject("sale_number", Long.class);
                            return new WorkOrderView(
                                    row.getObject("id", UUID.class),
                                    code(row.getLong("number")),
                                    row.getObject("branch_id", UUID.class),
                                    WorkOrderStatus.valueOf(row.getString("status")),
                                    customerName(row),
                                    row.getString("phone"),
                                    receivedItem(row),
                                    row.getString("problem"),
                                    promised == null ? null : promised.toLocalDate(),
                                    row.getTimestamp("received_at").toInstant(),
                                    joined(row.getString("staff_first"), row.getString("staff_surname"), null),
                                    items,
                                    items.stream().mapToLong(WorkOrderItemView::totalCents).sum(),
                                    items.stream().filter(item -> item.decision() == ItemDecision.APPROVED).mapToLong(WorkOrderItemView::totalCents).sum(),
                                    (int) items.stream().filter(item -> item.decision() == ItemDecision.PENDING).count(),
                                    steps,
                                    row.getObject("sale_id", UUID.class),
                                    saleNumber == null ? null : SaleRules.code(saleNumber));
                        },
                        orderId)
                .stream()
                .findFirst();
    }

    @Override
    public List<WorkOrderRow> branchOrders(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT * FROM (
                    SELECT o.*, %s AS status, %s AS approved_cents, %s AS pending_count FROM work_order o WHERE o.branch_id = ?) x
                ORDER BY (status IN ('DELIVERED', 'CANCELLED')),
                         CASE WHEN status IN ('DELIVERED', 'CANCELLED') THEN NULL ELSE received_at END ASC,
                         received_at DESC
                LIMIT 300
                """.formatted(STATUS, APPROVED, PENDING),
                (row, index) -> {
                    var promised = row.getDate("promised_on");
                    return new WorkOrderRow(
                            row.getObject("id", UUID.class), code(row.getLong("number")), WorkOrderStatus.valueOf(row.getString("status")), customerName(row),
                            row.getString("item_description"), row.getString("plate"), row.getLong("approved_cents"), row.getInt("pending_count"),
                            promised == null ? null : promised.toLocalDate(), row.getTimestamp("received_at").toInstant());
                },
                branchId);
    }

    /** Read in one query before the items, never a query inside another. */
    private static HashMap<UUID, List<String>> serialsOf(JdbcTemplate jdbc, UUID orderId) {
        var serials = new HashMap<UUID, List<String>>();
        jdbc.query(
                """
                SELECT s.item_id, s.serial FROM work_order_item_serial s JOIN work_order_item i ON i.id = s.item_id
                WHERE i.work_order_id = ? ORDER BY s.serial
                """,
                (RowCallbackHandler) row -> serials.computeIfAbsent(row.getObject("item_id", UUID.class), key -> new ArrayList<>()).add(row.getString("serial")),
                orderId);
        return serials;
    }

    private static ReceivedItem receivedItem(ResultSet row) throws SQLException {
        return new ReceivedItem(
                row.getString("item_description"), row.getString("plate"), row.getString("brand"), row.getString("model"), row.getObject("mileage", Integer.class),
                row.getString("serial"), row.getString("condition"), row.getString("accessories"));
    }

    private static String code(long number) {
        return "OT-%08d".formatted(number);
    }

    private static String customerName(ResultSet row) throws SQLException {
        return joined(row.getString("first_names"), row.getString("paternal_surname"), row.getString("maternal_surname"));
    }

    /** A name is built only to show it, from its separate parts. */
    private static String joined(String first, String second, String third) {
        var name = Stream.of(first, second, third).filter(part -> part != null && !part.isBlank()).collect(Collectors.joining(" "));
        return name.isEmpty() ? null : name;
    }
}
