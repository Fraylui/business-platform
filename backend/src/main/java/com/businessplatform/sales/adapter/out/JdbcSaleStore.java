package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.sales.domain.SaleModels.SaleLineView;
import com.businessplatform.sales.domain.SaleModels.SalePaymentView;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.tenancy.TenancyService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSaleStore implements SaleStore {

    private final TenancyService tenancy;

    JdbcSaleStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public boolean allowsSaleWithoutStock(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT allow_sale_without_stock FROM sale_setting", Boolean.class));
    }

    @Override
    public void changeAllowSaleWithoutStock(UUID businessId, boolean allowed) {
        jdbc(businessId).update("UPDATE sale_setting SET allow_sale_without_stock = ?", allowed);
    }

    @Override
    public long nextNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE sale_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The sale counter is missing");
        }
        return number;
    }

    @Override
    public void save(UUID businessId, NewSale sale) {
        var jdbc = jdbc(businessId);
        jdbc.update(
                """
                INSERT INTO sale (id, number, branch_id, sold_by, subtotal_cents, discount_cents, total_cents)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                sale.id(), sale.number(), sale.branchId(), sale.soldBy(), sale.subtotalCents(), sale.discountCents(), sale.totalCents());
        for (var position = 0; position < sale.lines().size(); position++) {
            saveLine(jdbc, sale, position);
        }
        var payment = sale.payment();
        jdbc.update(
                "INSERT INTO sale_payment (sale_id, method, amount_cents, tendered_cents, change_cents) VALUES (?, ?, ?, ?, ?)",
                sale.id(), payment.method().name(), payment.amountCents(), payment.tenderedCents(), payment.changeCents());
    }

    private static void saveLine(JdbcTemplate jdbc, NewSale sale, int position) {
        var line = sale.lines().get(position);
        jdbc.update(
                """
                INSERT INTO sale_line (id, sale_id, position, product_id, variant_id, product_name, variant_name, presentation_name, factor, quantity,
                                       base_quantity, list_price_cents, unit_price_cents, total_cents, cost_cents, shortage_quantity, prescription_verified)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                line.id(), sale.id(), position, line.productId(), line.variantId(), line.productName(), line.variantName(), line.presentationName(),
                line.factor(), line.quantity(), line.baseQuantity(), line.listPriceCents(), line.unitPriceCents(), line.totalCents(), line.costCents(),
                line.shortageQuantity(), line.prescriptionVerified());
        for (var serial : line.serials()) {
            jdbc.update("INSERT INTO sale_line_serial (sale_line_id, serial) VALUES (?, ?)", line.id(), serial);
        }
        if (line.shortageQuantity() > 0) {
            jdbc.update(
                    "INSERT INTO sale_shortage (sale_line_id, branch_id, product_id, variant_id, quantity) VALUES (?, ?, ?, ?, ?)",
                    line.id(), sale.branchId(), line.productId(), line.variantId(), line.shortageQuantity());
        }
    }

    @Override
    public Optional<SaleDetail> find(UUID businessId, UUID saleId) {
        var jdbc = jdbc(businessId);
        var lines = jdbc.query(
                """
                SELECT id, product_id, product_name, variant_name, presentation_name, quantity, list_price_cents, unit_price_cents, total_cents, shortage_quantity
                FROM sale_line WHERE sale_id = ? ORDER BY position
                """,
                (row, index) -> {
                    var lineId = row.getObject("id", UUID.class);
                    return new SaleLineView(
                            lineId,
                            row.getObject("product_id", UUID.class),
                            row.getString("product_name"),
                            row.getString("variant_name"),
                            row.getString("presentation_name"),
                            row.getLong("quantity"),
                            row.getLong("list_price_cents"),
                            row.getLong("unit_price_cents"),
                            row.getLong("total_cents"),
                            row.getLong("shortage_quantity"),
                            serialsOf(jdbc, lineId));
                },
                saleId);
        return jdbc.query(
                        """
                        SELECT s.id, s.number, s.sold_at, s.branch_id, s.sold_by, s.subtotal_cents, s.discount_cents, s.total_cents,
                               p.method, p.amount_cents, p.tendered_cents, p.change_cents, staff.first_names, staff.paternal_surname
                        FROM sale s
                        JOIN sale_payment p ON p.sale_id = s.id
                        LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                        WHERE s.id = ?
                        """,
                        (row, index) -> new SaleDetail(
                                row.getObject("id", UUID.class),
                                row.getLong("number"),
                                SaleRules.code(row.getLong("number")),
                                row.getTimestamp("sold_at").toInstant(),
                                row.getObject("branch_id", UUID.class),
                                row.getObject("sold_by", UUID.class),
                                row.getString("first_names") == null ? null : row.getString("first_names") + " " + row.getString("paternal_surname"),
                                row.getLong("subtotal_cents"),
                                row.getLong("discount_cents"),
                                row.getLong("total_cents"),
                                new SalePaymentView(
                                        PaymentMethod.valueOf(row.getString("method")),
                                        row.getLong("amount_cents"),
                                        row.getObject("tendered_cents", Long.class),
                                        row.getLong("change_cents")),
                                lines),
                        saleId)
                .stream()
                .findFirst();
    }

    private static List<String> serialsOf(JdbcTemplate jdbc, UUID lineId) {
        return jdbc.queryForList("SELECT serial FROM sale_line_serial WHERE sale_line_id = ? ORDER BY serial", String.class, lineId);
    }
}
