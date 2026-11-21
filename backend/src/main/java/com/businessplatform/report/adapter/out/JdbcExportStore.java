package com.businessplatform.report.adapter.out;

import com.businessplatform.report.application.port.ExportStore;
import com.businessplatform.tenancy.TenancyService;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.TransactionDefinition;

/**
 * Each sheet is one query whose column names are the headers people read. Money goes out in soles with two decimals,
 * quantities in units with the decimals they need, and times in Peru's time.
 */
@Repository
class JdbcExportStore implements ExportStore {

    private static final String PERSON = "nullif(concat_ws(' ', %1$s.first_names, %1$s.paternal_surname, %1$s.maternal_surname), '')";
    private static final String PARTY = "coalesce(%1$s.trade_name, %1$s.legal_name, nullif(concat_ws(' ', %1$s.first_names, %1$s.paternal_surname, %1$s.maternal_surname), ''))";

    private static String money(String cents) {
        return "to_char(%s / 100.0, 'FM9999999990.00')".formatted(cents);
    }

    private static String quantity(String thousandths) {
        return "trim_scale(%s / 1000.0)::text".formatted(thousandths);
    }

    private static String time(String instant) {
        return "to_char(%s AT TIME ZONE 'America/Lima', 'YYYY-MM-DD HH24:MI')".formatted(instant);
    }

    private static final Map<Sheet, String> QUERIES = Map.ofEntries(
            Map.entry(Sheet.PRODUCTS, """
                    SELECT p.name AS "Producto", p.brand AS "Marca", pl.name AS "Línea", p.unit AS "Unidad",
                           pr.name AS "Presentación", %s AS "Unidades por presentación", %s AS "Precio",
                           (SELECT string_agg(b.code, ' ') FROM product_barcode b WHERE b.presentation_id = pr.id) AS "Códigos de barras",
                           %s AS "Stock mínimo", p.status AS "Estado"
                    FROM product p LEFT JOIN product_line pl ON pl.id = p.line_id LEFT JOIN product_presentation pr ON pr.product_id = p.id
                    ORDER BY p.name, pr.factor
                    """.formatted(quantity("pr.factor"), money("pr.price_cents"), quantity("p.minimum_stock"))),
            Map.entry(Sheet.STOCK, """
                    SELECT br.name AS "Local", p.name AS "Producto", v.name AS "Variante", lot.code AS "Lote", lot.expires_on::text AS "Vence",
                           %s AS "Cantidad", %s AS "Valor a costo"
                    FROM stock_balance sb
                    JOIN stock_location loc ON loc.id = sb.location_id JOIN branch br ON br.id = loc.branch_id
                    JOIN product p ON p.id = sb.product_id JOIN product_variant v ON v.id = sb.variant_id
                    LEFT JOIN stock_lot lot ON lot.id = sb.lot_id
                    WHERE sb.quantity <> 0
                    ORDER BY br.name, p.name, v.name
                    """.formatted(quantity("sb.quantity"), money("sb.value_cents"))),
            Map.entry(Sheet.SALES, """
                    SELECT %s AS "Fecha y hora", 'CI-' || lpad(s.number::text, 8, '0') AS "Código", br.name AS "Local", %s AS "Vendedor",
                           %s AS "Subtotal", %s AS "Descuento", %s AS "Total"
                    FROM sale s JOIN branch br ON br.id = s.branch_id LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                    ORDER BY s.sold_at
                    """.formatted(time("s.sold_at"), PERSON.formatted("staff"), money("s.subtotal_cents"), money("s.discount_cents"), money("s.total_cents"))),
            Map.entry(Sheet.SALE_LINES, """
                    SELECT 'CI-' || lpad(s.number::text, 8, '0') AS "Venta", l.product_name AS "Producto", l.variant_name AS "Variante",
                           l.presentation_name AS "Presentación", %s AS "Cantidad", %s AS "Precio unitario", %s AS "Total", %s AS "Costo"
                    FROM sale_line l JOIN sale s ON s.id = l.sale_id
                    ORDER BY s.sold_at, l.position
                    """.formatted(quantity("l.quantity"), money("l.unit_price_cents"), money("l.total_cents"), money("l.cost_cents"))),
            Map.entry(Sheet.SALE_PAYMENTS, """
                    SELECT 'CI-' || lpad(s.number::text, 8, '0') AS "Venta", p.method AS "Medio de pago", %s AS "Monto"
                    FROM sale_payment p JOIN sale s ON s.id = p.sale_id
                    ORDER BY s.sold_at
                    """.formatted(money("p.amount_cents"))),
            Map.entry(Sheet.SALE_RETURNS, """
                    SELECT %s AS "Fecha y hora", 'DV-' || lpad(r.number::text, 8, '0') AS "Código", 'CI-' || lpad(s.number::text, 8, '0') AS "Venta",
                           br.name AS "Local", CASE r.kind WHEN 'VOID' THEN 'Anulación' ELSE 'Devolución' END AS "Tipo", r.reason AS "Motivo",
                           %s AS "Total", %s AS "Devuelto en dinero", r.refund_method AS "Medio", %s AS "A cuenta del cliente"
                    FROM sale_return r JOIN sale s ON s.id = r.sale_id JOIN branch br ON br.id = r.branch_id
                    ORDER BY r.recorded_at
                    """.formatted(time("r.recorded_at"), money("r.total_cents"), money("r.refund_cents"), money("r.credit_cents"))),
            Map.entry(Sheet.CUSTOMERS, """
                    SELECT %s AS "Cliente", c.phone AS "Celular", c.document_type AS "Documento", c.document_number AS "Número",
                           %s AS "Límite de fiado", c.note AS "Nota", %s AS "Registrado"
                    FROM customer c ORDER BY 1
                    """.formatted(PARTY.formatted("c"), money("c.credit_limit_cents"), time("c.created_at"))),
            Map.entry(Sheet.SUPPLIERS, """
                    SELECT %s AS "Proveedor", s.legal_name AS "Razón social", s.phone AS "Celular", s.document_type AS "Documento",
                           s.document_number AS "Número", s.credit_days AS "Días de crédito"
                    FROM supplier s ORDER BY 1
                    """.formatted(PARTY.formatted("s"))),
            Map.entry(Sheet.PURCHASES, """
                    SELECT pu.purchased_on::text AS "Fecha", 'CP-' || lpad(pu.number::text, 8, '0') AS "Código", br.name AS "Local", %s AS "Proveedor",
                           pu.document_type AS "Comprobante", pu.document_series AS "Serie", pu.document_number AS "Número",
                           %s AS "Total", %s AS "IGV", pu.due_on::text AS "Vence"
                    FROM purchase pu JOIN branch br ON br.id = pu.branch_id LEFT JOIN supplier s ON s.id = pu.supplier_id
                    ORDER BY pu.purchased_on, pu.number
                    """.formatted(PARTY.formatted("s"), money("pu.total_cents"), money("pu.tax_cents"))),
            Map.entry(Sheet.PURCHASE_LINES, """
                    SELECT 'CP-' || lpad(pu.number::text, 8, '0') AS "Compra", l.product_name AS "Producto", l.presentation_name AS "Presentación",
                           %s AS "Cantidad", %s AS "Total", %s AS "Costo al stock"
                    FROM purchase_line l JOIN purchase pu ON pu.id = l.purchase_id
                    ORDER BY pu.purchased_on, pu.number, l.position
                    """.formatted(quantity("l.quantity"), money("l.total_cents"), money("l.cost_cents"))),
            Map.entry(Sheet.STOCK_MOVEMENTS, """
                    SELECT %s AS "Fecha y hora", br.name AS "Local", p.name AS "Producto", m.type AS "Movimiento", %s AS "Cantidad",
                           %s AS "Valor a costo", %s AS "Queda", m.note AS "Nota", %s AS "Persona"
                    FROM stock_movement m
                    JOIN stock_location loc ON loc.id = m.location_id JOIN branch br ON br.id = loc.branch_id
                    JOIN product p ON p.id = m.product_id LEFT JOIN staff_member staff ON staff.person_id = m.actor_id
                    ORDER BY m.occurred_at
                    """.formatted(time("m.occurred_at"), quantity("m.quantity"), money("m.value_cents"), quantity("m.balance_after"), PERSON.formatted("staff"))));

    private final TenancyService tenancy;

    JdbcExportStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    @Override
    public <T> T inOnePicture(UUID businessId, Supplier<T> reads) {
        var transaction = tenancy.open(businessId).transaction();
        transaction.setReadOnly(true);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return transaction.execute(status -> {
            // A download that stalls must not hold the business's connection for long.
            tenancy.open(businessId).jdbc().execute("SET LOCAL statement_timeout = '5min'");
            return reads.get();
        });
    }

    /** Rows come from the database a thousand at a time and go straight to the file. */
    @Override
    public void read(UUID businessId, Sheet sheet, Rows rows) {
        var jdbc = new JdbcTemplate(tenancy.open(businessId).jdbc().getDataSource());
        jdbc.setFetchSize(1000);
        var named = new boolean[] {false};
        jdbc.query(QUERIES.get(sheet), result -> {
            var columns = result.getMetaData().getColumnCount();
            if (!named[0]) {
                rows.header(labels(result.getMetaData()));
                named[0] = true;
            }
            var row = new ArrayList<String>(columns);
            for (var column = 1; column <= columns; column++) {
                row.add(result.getString(column));
            }
            rows.row(row);
        });
        if (!named[0]) {
            rows.header(jdbc.query("SELECT * FROM (" + QUERIES.get(sheet) + ") x LIMIT 0", (ResultSetExtractor<List<String>>) result -> labels(result.getMetaData())));
        }
    }

    private static List<String> labels(ResultSetMetaData metadata) throws SQLException {
        var names = new ArrayList<String>();
        for (var column = 1; column <= metadata.getColumnCount(); column++) {
            names.add(metadata.getColumnLabel(column));
        }
        return names;
    }
}
