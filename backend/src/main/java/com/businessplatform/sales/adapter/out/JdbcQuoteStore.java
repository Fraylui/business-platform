package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.QuoteStore;
import com.businessplatform.sales.domain.QuoteModels.QuoteBuyer;
import com.businessplatform.sales.domain.QuoteModels.QuoteDetail;
import com.businessplatform.sales.domain.QuoteModels.QuoteLineView;
import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import com.businessplatform.sales.domain.QuoteModels.QuoteSummary;
import com.businessplatform.sales.domain.QuoteRules;
import com.businessplatform.tenancy.TenancyService;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcQuoteStore implements QuoteStore {

    /** The customer of the list as the list names them, or the buyer typed at the counter. */
    private static final String SELECT = """
            SELECT q.*,
                   coalesce(c.trade_name, c.legal_name,
                            c.first_names || coalesce(' ' || c.paternal_surname, '') || coalesce(' ' || c.maternal_surname, ''),
                            nullif(concat_ws(' ', q.buyer_first_names, q.buyer_paternal_surname, q.buyer_maternal_surname), '')) AS customer_name,
                   nullif(concat_ws(' ', staff.first_names, staff.paternal_surname), '') AS created_by_name
            FROM quote q
            LEFT JOIN customer c ON c.id = q.customer_id
            LEFT JOIN staff_member staff ON staff.person_id = q.created_by
            """;

    private final TenancyService tenancy;

    JdbcQuoteStore(TenancyService tenancy) {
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
    public long nextNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE quote_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The quote counter is missing");
        }
        return number;
    }

    @Override
    public int validDays(UUID businessId) {
        var days = jdbc(businessId).queryForObject("SELECT quote_valid_days FROM sale_setting", Integer.class);
        return days == null ? QuoteRules.DEFAULT_VALID_DAYS : days;
    }

    @Override
    public void insert(UUID businessId, NewQuote quote) {
        var jdbc = jdbc(businessId);
        var buyer = quote.buyer();
        jdbc.update(
                """
                INSERT INTO quote (id, number, branch_id, customer_id, buyer_first_names, buyer_paternal_surname, buyer_maternal_surname, buyer_phone,
                                   valid_until, total_cents, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                quote.id(), quote.number(), quote.branchId(), quote.customerId(),
                buyer == null ? null : buyer.firstNames(), buyer == null ? null : buyer.paternalSurname(),
                buyer == null ? null : buyer.maternalSurname(), buyer == null ? null : buyer.phone(),
                Date.valueOf(quote.validUntil()), quote.totalCents(), quote.createdBy());
        for (var position = 0; position < quote.lines().size(); position++) {
            var line = quote.lines().get(position);
            jdbc.update(
                    """
                    INSERT INTO quote_line (quote_id, position, product_id, variant_id, presentation_id, product_name, variant_name, presentation_name,
                                            quantity, normal_price_cents, unit_price_cents, total_cents, price_source)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    quote.id(), position, line.productId(), line.variantId(), line.presentationId(), line.productName(), line.variantName(),
                    line.presentationName(), line.quantity(), line.normalPriceCents(), line.unitPriceCents(), line.totalCents(), line.priceSource().name());
        }
    }

    @Override
    public Optional<QuoteDetail> find(UUID businessId, UUID quoteId, LocalDate today) {
        var jdbc = jdbc(businessId);
        var lines = jdbc.query(
                "SELECT * FROM quote_line WHERE quote_id = ? ORDER BY position",
                (row, index) -> new QuoteLineView(
                        row.getObject("product_id", UUID.class),
                        row.getObject("variant_id", UUID.class),
                        row.getObject("presentation_id", UUID.class),
                        row.getString("product_name"),
                        row.getString("variant_name"),
                        row.getString("presentation_name"),
                        row.getLong("quantity"),
                        row.getLong("normal_price_cents"),
                        row.getLong("unit_price_cents"),
                        row.getLong("total_cents"),
                        PriceSource.valueOf(row.getString("price_source"))),
                quoteId);
        return jdbc.query(SELECT + " WHERE q.id = ?", (row, index) -> {
            var buyer = row.getString("buyer_first_names") == null && row.getString("buyer_phone") == null ? null : new QuoteBuyer(
                    row.getString("buyer_first_names"), row.getString("buyer_paternal_surname"), row.getString("buyer_maternal_surname"), row.getString("buyer_phone"));
            var number = row.getLong("number");
            return new QuoteDetail(
                    row.getObject("id", UUID.class),
                    number,
                    QuoteRules.code(number),
                    row.getObject("branch_id", UUID.class),
                    row.getObject("customer_id", UUID.class),
                    row.getString("customer_name"),
                    buyer,
                    row.getDate("valid_until").toLocalDate(),
                    status(row, today),
                    row.getObject("sale_id", UUID.class),
                    row.getLong("total_cents"),
                    row.getTimestamp("created_at").toInstant(),
                    row.getObject("created_by", UUID.class),
                    row.getString("created_by_name"),
                    lines);
        }, quoteId).stream().findFirst();
    }

    @Override
    public Optional<QuoteDetail> lock(UUID businessId, UUID quoteId, LocalDate today) {
        jdbc(businessId).query("SELECT 1 FROM quote WHERE id = ? FOR UPDATE", row -> {}, quoteId);
        return find(businessId, quoteId, today);
    }

    @Override
    public List<QuoteSummary> search(UUID businessId, QuoteStatus status, String text, LocalDate today, int limit) {
        var where = new ArrayList<String>();
        var values = new ArrayList<Object>();
        if (status != null) {
            switch (status) {
                case OPEN -> {
                    where.add("q.status = 'OPEN' AND q.valid_until >= ?");
                    values.add(Date.valueOf(today));
                }
                case EXPIRED -> {
                    where.add("q.status = 'OPEN' AND q.valid_until < ?");
                    values.add(Date.valueOf(today));
                }
                default -> {
                    where.add("q.status = ?");
                    values.add(status.name());
                }
            }
        }
        if (text != null && !text.isBlank()) {
            var cleaned = text.strip();
            // "12", "000012" or "P-000012" is a quote number; anything else is a name or a mobile.
            if (cleaned.matches("(?i)(P-?)?\\d{1,6}")) {
                where.add("q.number = ?");
                values.add(Long.parseLong(cleaned.replaceAll("\\D", "")));
            } else {
                where.add("""
                        concat_ws(' ', c.trade_name, c.legal_name, c.first_names, c.paternal_surname, c.maternal_surname,
                                  q.buyer_first_names, q.buyer_paternal_surname, q.buyer_maternal_surname, q.buyer_phone) ILIKE ?
                        """);
                values.add("%" + cleaned.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
            }
        }
        values.add(limit);
        return jdbc(businessId).query(
                SELECT + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where)) + " ORDER BY q.number DESC LIMIT ?",
                (row, index) -> {
                    var number = row.getLong("number");
                    return new QuoteSummary(
                            row.getObject("id", UUID.class), number, QuoteRules.code(number), row.getObject("branch_id", UUID.class),
                            row.getObject("created_by", UUID.class), row.getString("customer_name"), row.getDate("valid_until").toLocalDate(),
                            status(row, today), row.getLong("total_cents"), row.getTimestamp("created_at").toInstant());
                },
                values.toArray());
    }

    @Override
    public boolean markVoided(UUID businessId, UUID quoteId) {
        return jdbc(businessId).update("UPDATE quote SET status = 'VOIDED' WHERE id = ? AND status = 'OPEN'", quoteId) == 1;
    }

    @Override
    public boolean markConverted(UUID businessId, UUID quoteId, UUID saleId) {
        return jdbc(businessId).update("UPDATE quote SET status = 'CONVERTED', sale_id = ? WHERE id = ? AND status = 'OPEN'", saleId, quoteId) == 1;
    }

    private static QuoteStatus status(ResultSet row, LocalDate today) throws SQLException {
        return QuoteRules.status(row.getString("status"), row.getDate("valid_until").toLocalDate(), today);
    }
}
