package com.businessplatform.taxmonth.adapter.out;

import com.businessplatform.taxmonth.application.port.TaxMonthStore;
import com.businessplatform.taxmonth.domain.SunatComparison;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Sums over sales, returns and purchases of one business, read like the reports read them. A sale voided the same day
 * counts as never made; a later return takes its lines back in the month it was recorded.
 */
@Repository
class JdbcTaxMonthStore implements TaxMonthStore {

    private static final String NOT_VOIDED = "NOT EXISTS (SELECT 1 FROM sale_return v WHERE v.sale_id = s.id AND v.kind = 'VOID')";

    private final TenancyService tenancy;

    JdbcTaxMonthStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public Profile profile(UUID businessId) {
        return jdbc(businessId).queryForObject("SELECT regime, ruc, igv_plan FROM tax_profile",
                (row, i) -> new Profile(row.getString("regime"), row.getString("ruc"), row.getString("igv_plan")));
    }

    @Override
    public List<SalesGroup> sales(UUID businessId, Instant from, Instant until) {
        return jdbc(businessId).query("""
                WITH lines AS (
                    SELECT coalesce(p.tax_treatment, 'TAXED') AS treatment, p.tax_rate_bp AS rate, sl.total_cents AS amount
                    FROM sale s JOIN sale_line sl ON sl.sale_id = s.id LEFT JOIN product p ON p.id = sl.product_id
                    WHERE s.sold_at >= ? AND s.sold_at < ? AND %s
                    UNION ALL
                    SELECT coalesce(p.tax_treatment, 'TAXED'), p.tax_rate_bp, -rl.amount_cents
                    FROM sale_return r JOIN sale_return_line rl ON rl.return_id = r.id
                    JOIN sale_line sl ON sl.id = rl.sale_line_id LEFT JOIN product p ON p.id = sl.product_id
                    WHERE r.kind = 'RETURN' AND r.recorded_at >= ? AND r.recorded_at < ?)
                SELECT treatment, rate, sum(amount) AS total FROM lines GROUP BY treatment, rate
                """.formatted(NOT_VOIDED),
                (row, i) -> new SalesGroup(row.getString("treatment"), row.getObject("rate", Integer.class), row.getLong("total")),
                Timestamp.from(from), Timestamp.from(until), Timestamp.from(from), Timestamp.from(until));
    }

    @Override
    public long netSalesTotal(UUID businessId, Instant from, Instant until) {
        var total = jdbc(businessId).queryForObject("""
                SELECT coalesce((SELECT sum(s.total_cents) FROM sale s WHERE s.sold_at >= ? AND s.sold_at < ? AND %s), 0)
                     - coalesce((SELECT sum(r.total_cents) FROM sale_return r WHERE r.kind = 'RETURN' AND r.recorded_at >= ? AND r.recorded_at < ?), 0)
                """.formatted(NOT_VOIDED), Long.class, Timestamp.from(from), Timestamp.from(until), Timestamp.from(from), Timestamp.from(until));
        return total == null ? 0 : total;
    }

    @Override
    public Purchases purchases(UUID businessId, LocalDate from, LocalDate until) {
        return jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(total_cents), 0) AS total, coalesce(sum(tax_cents), 0) AS tax FROM purchase WHERE purchased_on >= ? AND purchased_on < ?",
                (row, i) -> new Purchases(row.getLong("total"), row.getLong("tax")), Date.valueOf(from), Date.valueOf(until));
    }

    @Override
    public List<CashPurchase> cashPurchases(UUID businessId, LocalDate from, LocalDate until, long thresholdCents) {
        return jdbc(businessId).query("""
                SELECT pu.id, pu.number, pu.purchased_on, pu.total_cents, sum(pp.amount_cents) AS cash,
                       coalesce(su.trade_name, su.legal_name, concat_ws(' ', su.first_names, su.paternal_surname)) AS supplier
                FROM purchase pu
                JOIN purchase_payment pp ON pp.purchase_id = pu.id AND pp.method = 'CASH'
                LEFT JOIN supplier su ON su.id = pu.supplier_id
                WHERE pu.purchased_on >= ? AND pu.purchased_on < ? AND pu.total_cents >= ?
                GROUP BY pu.id, su.id
                ORDER BY pu.purchased_on, pu.number
                """, (row, i) -> new CashPurchase(row.getObject("id", UUID.class), row.getLong("number"), row.getObject("purchased_on", LocalDate.class),
                row.getString("supplier"), row.getLong("total_cents"), row.getLong("cash")), Date.valueOf(from), Date.valueOf(until), thresholdCents);
    }

    @Override
    public boolean sunatCheckEnabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'SUNAT_CHECK')", Boolean.class));
    }

    @Override
    public List<SunatComparison.RecordedReceipt> purchaseReceipts(UUID businessId, LocalDate from, LocalDate until) {
        return jdbc(businessId).query("""
                SELECT CASE pu.document_type WHEN 'INVOICE' THEN '01' ELSE '03' END AS doc_type, coalesce(pu.document_series, '') AS series,
                       pu.document_number::bigint AS number, pu.purchased_on, pu.tax_cents, pu.total_cents,
                       CASE WHEN su.document_type = 'RUC' THEN su.document_number ELSE '' END AS supplier_doc,
                       coalesce(su.trade_name, su.legal_name, concat_ws(' ', su.first_names, su.paternal_surname), '') AS supplier
                FROM purchase pu LEFT JOIN supplier su ON su.id = pu.supplier_id
                WHERE pu.purchased_on >= ? AND pu.purchased_on < ? AND pu.document_type IN ('INVOICE', 'RECEIPT') AND pu.document_number IS NOT NULL
                """, (row, i) -> new SunatComparison.RecordedReceipt(row.getString("doc_type"), row.getString("series"), row.getLong("number"),
                row.getObject("purchased_on", LocalDate.class), row.getString("supplier_doc"), row.getString("supplier"), row.getLong("tax_cents"),
                row.getLong("total_cents")), Date.valueOf(from), Date.valueOf(until));
    }

    @Override
    public List<SunatComparison.RecordedReceipt> issuedReceipts(UUID businessId, LocalDate from, LocalDate until) {
        return jdbc(businessId).query("""
                SELECT CASE kind WHEN 'INVOICE' THEN '01' WHEN 'RECEIPT' THEN '03' ELSE '07' END AS doc_type, series, number, issue_day,
                       buyer_doc_number, buyer_name, tax_cents, payable_cents
                FROM einvoice_receipt
                WHERE issue_day >= ? AND issue_day < ? AND status NOT IN ('REJECTED', 'VOIDED')
                """, (row, i) -> new SunatComparison.RecordedReceipt(row.getString("doc_type"), row.getString("series"), row.getLong("number"),
                row.getObject("issue_day", LocalDate.class), row.getString("buyer_doc_number"), row.getString("buyer_name"), row.getLong("tax_cents"),
                row.getLong("payable_cents")), Date.valueOf(from), Date.valueOf(until));
    }
}
