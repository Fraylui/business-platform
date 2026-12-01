package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.application.port.SaleStore.WalletState;
import com.businessplatform.sales.domain.SaleModels.DaySummary;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleModels.ReturnDestination;
import com.businessplatform.sales.domain.SaleModels.ReturnKind;
import com.businessplatform.sales.domain.SaleModels.ReturnLineView;
import com.businessplatform.sales.domain.SaleModels.ReturnView;
import com.businessplatform.sales.domain.SaleModels.SaleCreditView;
import com.businessplatform.sales.domain.SaleModels.SaleDetail;
import com.businessplatform.sales.domain.SaleModels.SaleLineView;
import com.businessplatform.sales.domain.SaleModels.SaleMethodTotal;
import com.businessplatform.sales.domain.SaleModels.SalePaymentView;
import com.businessplatform.sales.domain.SaleModels.SaleRow;
import com.businessplatform.sales.domain.SaleModels.SaleSettings;
import com.businessplatform.sales.domain.SaleModels.ShortageView;
import com.businessplatform.sales.domain.SaleModels.UnregisteredItem;
import com.businessplatform.sales.domain.SaleModels.WalletPending;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.tenancy.TenancyService;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import java.sql.Timestamp;
import java.time.Instant;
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
    public List<BranchName> branchNames(UUID businessId) {
        return jdbc(businessId).query(
                "SELECT id, name, is_main FROM branch ORDER BY is_main DESC, name",
                (row, index) -> new BranchName(row.getObject("id", UUID.class), row.getString("name"), row.getBoolean("is_main")));
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public boolean activeStaff(UUID businessId, UUID personId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM staff_member WHERE person_id = ? AND status = 'active')", Boolean.class, personId));
    }

    @Override
    public List<UUID> frequentProducts(UUID businessId, UUID branchId, int limit) {
        return jdbc(businessId).queryForList(
                """
                SELECT l.product_id
                FROM sale_line l
                JOIN sale s ON s.id = l.sale_id
                JOIN product p ON p.id = l.product_id AND p.status = 'ACTIVE'
                WHERE s.branch_id = ? AND s.sold_at >= now() - interval '30 days'
                GROUP BY l.product_id
                ORDER BY count(*) DESC, l.product_id
                LIMIT ?
                """,
                UUID.class,
                branchId,
                limit);
    }

    @Override
    public boolean namesPrescriptionProduct(UUID businessId, String typedName) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                """
                WITH typed AS (
                    SELECT ' ' || regexp_replace(translate(lower(?), 'áàäâéèëêíìïîóòöôúùüûñ', 'aaaaeeeeiiiioooouuuun'), '[^a-z0-9]+', ' ', 'g') || ' ' AS words
                )
                SELECT EXISTS (
                    SELECT 1 FROM product p, typed
                    WHERE p.requires_prescription AND p.status = 'ACTIVE'
                      AND length(split_part(p.sale_search_text, ' ', 1)) >= 4
                      AND typed.words LIKE '% ' || split_part(p.sale_search_text, ' ', 1) || ' %'
                )
                """,
                Boolean.class,
                typedName));
    }

    @Override
    public boolean usesCustomerCredit(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'CUSTOMER_CREDIT')", Boolean.class));
    }

    @Override
    public boolean usesMiscItems(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'MISC_ITEMS')", Boolean.class));
    }

    @Override
    public SaleSettings settings(UUID businessId) {
        return jdbc(businessId).queryForObject(
                "SELECT allow_sale_without_stock, default_payment_method, allow_offline_sale, quote_valid_days FROM sale_setting",
                (row, index) -> new SaleSettings(
                        row.getBoolean("allow_sale_without_stock"), PaymentMethod.valueOf(row.getString("default_payment_method")), row.getBoolean("allow_offline_sale"),
                        row.getInt("quote_valid_days")));
    }

    @Override
    public void changeSettings(UUID businessId, SaleSettings settings) {
        jdbc(businessId).update(
                "UPDATE sale_setting SET allow_sale_without_stock = ?, default_payment_method = ?, allow_offline_sale = ?, quote_valid_days = ?",
                settings.allowSaleWithoutStock(),
                settings.defaultPaymentMethod().name(),
                settings.allowOfflineSale(),
                settings.quoteValidDays());
    }

    @Override
    public List<WalletPending> walletsPending(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT s.id, s.number, s.sold_at, p.method, p.amount_cents, staff.first_names, staff.paternal_surname
                FROM sale_payment p
                JOIN sale s ON s.id = p.sale_id
                LEFT JOIN wallet_review r ON r.sale_id = s.id
                LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                WHERE s.branch_id = ? AND NOT p.wallet_confirmed AND r.sale_id IS NULL
                ORDER BY s.sold_at
                LIMIT 200
                """,
                (row, index) -> new WalletPending(
                        row.getObject("id", UUID.class),
                        SaleRules.code(row.getLong("number")),
                        row.getTimestamp("sold_at").toInstant(),
                        fullName(row.getString("first_names"), row.getString("paternal_surname")),
                        PaymentMethod.valueOf(row.getString("method")),
                        row.getLong("amount_cents")),
                branchId);
    }

    @Override
    public boolean reviewWallet(UUID businessId, UUID saleId, boolean received, String note, UUID reviewedBy) {
        return jdbc(businessId).update(
                """
                INSERT INTO wallet_review (sale_id, received, note, reviewed_by)
                SELECT p.sale_id, ?, ?, ? FROM sale_payment p WHERE p.sale_id = ? AND NOT p.wallet_confirmed
                ON CONFLICT (sale_id) DO NOTHING
                """,
                received,
                note,
                reviewedBy,
                saleId) == 1;
    }

    private static String fullName(String firstNames, String surname) {
        return firstNames == null ? null : firstNames + " " + surname;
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
    public Optional<SaleDetail> findByOfflineRef(UUID businessId, String offlineRef) {
        return jdbc(businessId).queryForList("SELECT id FROM sale WHERE offline_ref = ?", UUID.class, offlineRef).stream()
                .findFirst()
                .flatMap(saleId -> find(businessId, saleId));
    }

    @Override
    public void save(UUID businessId, NewSale sale) {
        var jdbc = jdbc(businessId);
        jdbc.update(
                """
                INSERT INTO sale (id, number, branch_id, sold_by, sold_at, subtotal_cents, discount_cents, total_cents, offline_ref, price_changed, customer_id, quote_id)
                VALUES (?, ?, ?, ?, coalesce(?::timestamptz, now()), ?, ?, ?, ?, ?, ?, ?)
                """,
                sale.id(), sale.number(), sale.branchId(), sale.soldBy(), sale.soldAt() == null ? null : Timestamp.from(sale.soldAt()),
                sale.subtotalCents(), sale.discountCents(), sale.totalCents(), sale.offlineRef(), sale.priceChanged(), sale.customerId(), sale.quoteId());
        for (var position = 0; position < sale.lines().size(); position++) {
            saveLine(jdbc, sale, position);
        }
        var payment = sale.payment();
        jdbc.update(
                "INSERT INTO sale_payment (sale_id, method, amount_cents, tendered_cents, change_cents, wallet_confirmed) VALUES (?, ?, ?, ?, ?, ?)",
                sale.id(), payment.method().name(), payment.amountCents(), payment.tenderedCents(), payment.changeCents(), payment.walletConfirmed());
    }

    private static void saveLine(JdbcTemplate jdbc, NewSale sale, int position) {
        var line = sale.lines().get(position);
        jdbc.update(
                """
                INSERT INTO sale_line (id, sale_id, position, product_id, variant_id, product_name, variant_name, presentation_name, factor, quantity,
                                       base_quantity, list_price_cents, unit_price_cents, total_cents, cost_cents, shortage_quantity, prescription_verified,
                                       attended_by, normal_price_cents, price_source)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::uuid, ?, ?)
                """,
                line.id(), sale.id(), position, line.productId(), line.variantId(), line.productName(), line.variantName(), line.presentationName(),
                line.factor(), line.quantity(), line.baseQuantity(), line.listPriceCents(), line.unitPriceCents(), line.totalCents(), line.costCents(),
                line.shortageQuantity(), line.prescriptionVerified(), line.attendedBy(), line.normalPriceCents(), line.priceSource().name());
        for (var serial : line.serials()) {
            jdbc.update("INSERT INTO sale_line_serial (sale_line_id, serial) VALUES (?, ?)", line.id(), serial);
        }
        if (line.productId() == null) {
            jdbc.update("INSERT INTO unregistered_sale_item (sale_line_id, branch_id) VALUES (?, ?)", line.id(), sale.branchId());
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
                SELECT l.id, l.product_id, l.product_name, l.variant_name, l.presentation_name, l.quantity, l.list_price_cents, l.unit_price_cents,
                       l.total_cents, l.shortage_quantity, l.attended_by, staff.first_names, staff.paternal_surname,
                       coalesce(l.normal_price_cents, l.list_price_cents) AS normal_price_cents, l.price_source
                FROM sale_line l
                LEFT JOIN staff_member staff ON staff.person_id = l.attended_by
                WHERE l.sale_id = ? ORDER BY l.position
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
                            serialsOf(jdbc, lineId),
                            row.getObject("attended_by", UUID.class),
                            fullName(row.getString("first_names"), row.getString("paternal_surname")),
                            row.getObject("product_id") == null,
                            row.getLong("normal_price_cents"),
                            PriceSource.valueOf(row.getString("price_source")));
                },
                saleId);
        var credit = creditOf(jdbc, saleId);
        var returns = returnsOf(jdbc, saleId);
        return jdbc.query(
                        """
                        SELECT s.id, s.number, s.sold_at, s.branch_id, s.sold_by, s.subtotal_cents, s.discount_cents, s.total_cents,
                               s.offline_ref, s.price_changed,
                               p.method, p.amount_cents, p.tendered_cents, p.change_cents, p.wallet_confirmed OR coalesce(r.received, false) AS wallet_confirmed,
                               staff.first_names, staff.paternal_surname
                        FROM sale s
                        JOIN sale_payment p ON p.sale_id = s.id
                        LEFT JOIN wallet_review r ON r.sale_id = s.id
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
                                        row.getLong("change_cents"),
                                        row.getBoolean("wallet_confirmed")),
                                lines,
                                credit,
                                returns.stream().anyMatch(item -> item.kind() == ReturnKind.VOID),
                                returns.stream().mapToLong(ReturnView::totalCents).sum(),
                                returns,
                                row.getString("offline_ref"),
                                row.getBoolean("price_changed"),
                                null),
                        saleId)
                .stream()
                .findFirst();
    }

    /** Same filter for the list and the totals, so both always speak of the same sales. */
    private static final String DAY_FILTER = "s.branch_id = ? AND s.sold_at >= ? AND s.sold_at < ? AND (?::uuid IS NULL OR s.sold_by = ?::uuid)";

    private static Object[] dayValues(UUID branchId, Instant from, Instant to, UUID soldBy, Object... extra) {
        var values = new java.util.ArrayList<Object>(List.of(branchId, Timestamp.from(from), Timestamp.from(to)));
        values.add(soldBy);
        values.add(soldBy);
        values.addAll(List.of(extra));
        return values.toArray();
    }

    @Override
    public List<SaleRow> salesBetween(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy, int limit) {
        return jdbc(businessId).query(
                """
                SELECT s.id, s.number, s.sold_at, s.total_cents, s.offline_ref, s.price_changed, p.method, p.wallet_confirmed OR coalesce(r.received, false) AS wallet_confirmed,
                       staff.first_names, staff.paternal_surname,
                       (SELECT count(*) FROM sale_line l WHERE l.sale_id = s.id) AS line_count,
                       (SELECT l.product_name FROM sale_line l WHERE l.sale_id = s.id ORDER BY l.position LIMIT 1) AS first_product_name,
                       EXISTS (SELECT 1 FROM sale_return r WHERE r.sale_id = s.id AND r.kind = 'VOID') AS voided,
                       coalesce((SELECT sum(r.total_cents) FROM sale_return r WHERE r.sale_id = s.id), 0) AS returned_cents,
                       EXISTS (SELECT 1 FROM layaway_close c WHERE c.sale_id = s.id) AS from_layaway
                FROM sale s
                JOIN sale_payment p ON p.sale_id = s.id
                LEFT JOIN wallet_review r ON r.sale_id = s.id
                LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                WHERE %s
                ORDER BY s.sold_at DESC, s.number DESC
                LIMIT ?
                """.formatted(DAY_FILTER),
                (row, index) -> new SaleRow(
                        row.getObject("id", UUID.class),
                        SaleRules.code(row.getLong("number")),
                        row.getTimestamp("sold_at").toInstant(),
                        fullName(row.getString("first_names"), row.getString("paternal_surname")),
                        PaymentMethod.valueOf(row.getString("method")),
                        row.getLong("total_cents"),
                        row.getBoolean("wallet_confirmed"),
                        row.getInt("line_count"),
                        row.getString("first_product_name"),
                        row.getBoolean("voided"),
                        row.getLong("returned_cents"),
                        row.getBoolean("from_layaway"),
                        row.getString("offline_ref"),
                        row.getBoolean("price_changed")),
                dayValues(branchId, from, to, soldBy, limit));
    }

    @Override
    public DaySummary summaryBetween(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy, boolean withProfit) {
        var jdbc = jdbc(businessId);
        var byMethod = jdbc.query(
                """
                SELECT p.method, sum(p.amount_cents) AS amount_cents
                FROM sale s JOIN sale_payment p ON p.sale_id = s.id
                WHERE %s
                GROUP BY p.method
                ORDER BY p.method
                """.formatted(DAY_FILTER),
                (row, index) -> new SaleMethodTotal(PaymentMethod.valueOf(row.getString("method")), row.getLong("amount_cents")),
                dayValues(branchId, from, to, soldBy));
        return jdbc.queryForObject(
                """
                SELECT count(*) AS sales,
                       coalesce(sum(s.total_cents), 0) AS total_cents,
                       count(*) FILTER (WHERE s.total_cents <= ?) AS small_count,
                       coalesce(sum(s.total_cents) FILTER (WHERE s.total_cents <= ?), 0) AS small_cents,
                       coalesce((SELECT sum(l.total_cents) FROM sale_line l JOIN sale s ON s.id = l.sale_id WHERE l.product_id IS NULL AND %s), 0) AS misc_cents,
                       coalesce((SELECT sum(l.total_cents - l.cost_cents) FROM sale_line l JOIN sale s ON s.id = l.sale_id
                                 WHERE l.product_id IS NOT NULL AND %s), 0)
                     - coalesce((SELECT sum(rl.amount_cents - round(l.cost_cents::numeric * rl.quantity / l.quantity))
                                 FROM sale_return_line rl JOIN sale_line l ON l.id = rl.sale_line_id JOIN sale s ON s.id = l.sale_id
                                 WHERE l.product_id IS NOT NULL AND %s), 0) AS profit_cents,
                       coalesce((SELECT sum(m.amount_cents) FROM customer_credit_movement m JOIN sale s ON s.id = m.sale_id
                                 WHERE m.type = 'CHARGE' AND %s), 0) AS credit_cents,
                       coalesce((SELECT sum(CASE WHEN m.type = 'PAYMENT' THEN m.amount_cents ELSE -m.amount_cents END) FROM customer_credit_movement m
                                 WHERE m.type IN ('PAYMENT', 'REVERSAL') AND m.branch_id = ? AND m.recorded_at >= ? AND m.recorded_at < ?
                                   AND (?::uuid IS NULL OR m.recorded_by = ?::uuid)), 0) AS collected_cents,
                       coalesce((SELECT sum(r.total_cents) FROM sale_return r JOIN sale s ON s.id = r.sale_id WHERE %s), 0) AS returns_cents
                FROM sale s
                WHERE %s
                """.formatted(DAY_FILTER, DAY_FILTER, DAY_FILTER, DAY_FILTER, DAY_FILTER, DAY_FILTER),
                (row, index) -> new DaySummary(
                        row.getLong("sales"),
                        row.getLong("total_cents"),
                        byMethod,
                        row.getLong("small_count"),
                        row.getLong("small_cents"),
                        row.getLong("misc_cents"),
                        withProfit ? Long.valueOf(row.getLong("profit_cents")) : null,
                        row.getLong("credit_cents"),
                        row.getLong("collected_cents"),
                        row.getLong("returns_cents")),
                concat(new Object[] {SMALL_SALE_CENTS, SMALL_SALE_CENTS}, dayValues(branchId, from, to, soldBy), dayValues(branchId, from, to, soldBy), dayValues(branchId, from, to, soldBy),
                        dayValues(branchId, from, to, soldBy), dayValues(branchId, from, to, soldBy), dayValues(branchId, from, to, soldBy),
                        dayValues(branchId, from, to, soldBy)));
    }

    /** The Nuevo RUS lets sales of up to S/ 5 go in one daily receipt. */
    private static final long SMALL_SALE_CENTS = 500;

    private static Object[] concat(Object[]... parts) {
        return java.util.Arrays.stream(parts).flatMap(java.util.Arrays::stream).toArray();
    }

    @Override
    public List<ShortageView> pendingShortages(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT sh.id, sh.product_id, p.name, v.name AS variant_name, p.unit, sh.quantity, sh.created_at, s.number
                FROM sale_shortage sh
                JOIN product p ON p.id = sh.product_id
                JOIN product_variant v ON v.id = sh.variant_id
                JOIN sale_line l ON l.id = sh.sale_line_id
                JOIN sale s ON s.id = l.sale_id
                WHERE sh.branch_id = ? AND sh.resolved_at IS NULL
                ORDER BY sh.created_at DESC, sh.id
                LIMIT 200
                """,
                (row, index) -> new ShortageView(
                        row.getObject("id", UUID.class),
                        row.getObject("product_id", UUID.class),
                        row.getString("name"),
                        row.getString("variant_name"),
                        row.getString("unit"),
                        row.getLong("quantity"),
                        row.getTimestamp("created_at").toInstant(),
                        SaleRules.code(row.getLong("number"))),
                branchId);
    }

    @Override
    public Optional<UUID> shortageBranch(UUID businessId, UUID shortageId) {
        return jdbc(businessId).queryForList("SELECT branch_id FROM sale_shortage WHERE id = ?", UUID.class, shortageId).stream().findFirst();
    }

    @Override
    public boolean reviewShortage(UUID businessId, UUID shortageId, UUID reviewedBy) {
        return jdbc(businessId).update(
                "UPDATE sale_shortage SET resolved_at = now(), resolved_by = ? WHERE id = ? AND resolved_at IS NULL", reviewedBy, shortageId) == 1;
    }

    @Override
    public List<UnregisteredItem> unregisteredItems(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT l.id, s.id AS sale_id, s.number, s.sold_at, l.product_name, l.quantity, l.unit_price_cents, staff.first_names, staff.paternal_surname
                FROM unregistered_sale_item u
                JOIN sale_line l ON l.id = u.sale_line_id
                JOIN sale s ON s.id = l.sale_id
                LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                WHERE u.branch_id = ? AND u.outcome IS NULL
                ORDER BY u.created_at DESC, l.id
                LIMIT 200
                """,
                (row, index) -> new UnregisteredItem(
                        row.getObject("id", UUID.class),
                        row.getObject("sale_id", UUID.class),
                        SaleRules.code(row.getLong("number")),
                        row.getTimestamp("sold_at").toInstant(),
                        fullName(row.getString("first_names"), row.getString("paternal_surname")),
                        row.getString("product_name"),
                        row.getLong("quantity"),
                        row.getLong("unit_price_cents")),
                branchId);
    }

    @Override
    public Optional<UUID> unregisteredBranch(UUID businessId, UUID lineId) {
        return jdbc(businessId).queryForList("SELECT branch_id FROM unregistered_sale_item WHERE sale_line_id = ?", UUID.class, lineId).stream().findFirst();
    }

    @Override
    public boolean productExists(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM product WHERE id = ?)", Boolean.class, productId));
    }

    @Override
    public boolean resolveUnregistered(UUID businessId, UUID lineId, UUID productId, UUID resolvedBy) {
        return jdbc(businessId).update(
                """
                UPDATE unregistered_sale_item
                SET outcome = ?, product_id = ?::uuid, resolved_at = now(), resolved_by = ?
                WHERE sale_line_id = ? AND outcome IS NULL
                """,
                productId == null ? "DISMISSED" : "REGISTERED",
                productId,
                resolvedBy,
                lineId) == 1;
    }

    /** Read in steps, never a query inside another, so a request outside a transaction holds one connection at a time. */
    private static List<ReturnView> returnsOf(JdbcTemplate jdbc, UUID saleId) {
        var serials = new java.util.HashMap<UUID, List<String>>();
        jdbc.query(
                """
                SELECT s.return_line_id, s.serial FROM sale_return_line_serial s
                JOIN sale_return_line rl ON rl.id = s.return_line_id JOIN sale_return r ON r.id = rl.return_id
                WHERE r.sale_id = ? ORDER BY s.serial
                """,
                (org.springframework.jdbc.core.RowCallbackHandler) row -> serials
                        .computeIfAbsent(row.getObject("return_line_id", UUID.class), key -> new java.util.ArrayList<>())
                        .add(row.getString("serial")),
                saleId);
        var lines = new java.util.HashMap<UUID, List<ReturnLineView>>();
        jdbc.query(
                """
                SELECT rl.id, rl.return_id, rl.sale_line_id, l.product_name, rl.quantity, rl.amount_cents, rl.destination
                FROM sale_return_line rl JOIN sale_line l ON l.id = rl.sale_line_id JOIN sale_return r ON r.id = rl.return_id
                WHERE r.sale_id = ? ORDER BY l.position
                """,
                (org.springframework.jdbc.core.RowCallbackHandler) row -> {
                    var lineId = row.getObject("id", UUID.class);
                    lines.computeIfAbsent(row.getObject("return_id", UUID.class), key -> new java.util.ArrayList<>()).add(new ReturnLineView(
                            lineId, row.getObject("sale_line_id", UUID.class), row.getString("product_name"), row.getLong("quantity"), row.getLong("amount_cents"),
                            ReturnDestination.valueOf(row.getString("destination")), serials.getOrDefault(lineId, List.of())));
                },
                saleId);
        return jdbc.query(
                """
                SELECT r.*, staff.first_names, staff.paternal_surname
                FROM sale_return r LEFT JOIN staff_member staff ON staff.person_id = r.recorded_by
                WHERE r.sale_id = ? ORDER BY r.number
                """,
                (row, index) -> {
                    var id = row.getObject("id", UUID.class);
                    var method = row.getString("refund_method");
                    return new ReturnView(
                            id,
                            "DV-%08d".formatted(row.getLong("number")),
                            ReturnKind.valueOf(row.getString("kind")),
                            row.getString("reason"),
                            row.getLong("total_cents"),
                            row.getLong("credit_cents"),
                            row.getLong("refund_cents"),
                            method == null ? null : PaymentMethod.valueOf(method),
                            row.getTimestamp("recorded_at").toInstant(),
                            fullName(row.getString("first_names"), row.getString("paternal_surname")),
                            lines.getOrDefault(id, List.of()));
                },
                saleId);
    }

    @Override
    public Optional<Returnable> lockForReturn(UUID businessId, UUID saleId) {
        var jdbc = jdbc(businessId);
        if (jdbc.queryForList("SELECT id FROM sale WHERE id = ? FOR UPDATE", UUID.class, saleId).isEmpty()) {
            return Optional.empty();
        }
        return jdbc.query(
                        """
                        SELECT s.id, s.branch_id, s.sold_by, s.sold_at, s.total_cents, p.amount_cents, p.method, m.customer_id, coalesce(m.amount_cents, 0) AS credit_cents,
                               CASE WHEN p.wallet_confirmed OR w.received THEN 'ARRIVED' WHEN w.sale_id IS NULL THEN 'PENDING' ELSE 'MISSING' END AS wallet
                        FROM sale s
                        JOIN sale_payment p ON p.sale_id = s.id
                        LEFT JOIN wallet_review w ON w.sale_id = s.id
                        LEFT JOIN customer_credit_movement m ON m.sale_id = s.id AND m.type = 'CHARGE'
                        WHERE s.id = ?
                        """,
                        (row, index) -> new Returnable(
                                row.getObject("id", UUID.class), row.getObject("branch_id", UUID.class), row.getObject("sold_by", UUID.class),
                                row.getTimestamp("sold_at").toInstant(), row.getLong("total_cents"), row.getLong("amount_cents"),
                                PaymentMethod.valueOf(row.getString("method")), row.getObject("customer_id", UUID.class), row.getLong("credit_cents"),
                                WalletState.valueOf(row.getString("wallet"))),
                        saleId)
                .stream()
                .findFirst();
    }

    @Override
    public void markStockOperation(UUID businessId, UUID saleLineId, UUID operationId) {
        jdbc(businessId).update("INSERT INTO sale_line_stock_operation (sale_line_id, operation_id) VALUES (?, ?)", saleLineId, operationId);
    }

    @Override
    public List<ReturnableLine> returnableLines(UUID businessId, UUID saleId) {
        var jdbc = jdbc(businessId);
        return jdbc.query(
                """
                SELECT l.id, l.product_id, l.variant_id, l.product_name, l.factor, l.quantity, l.base_quantity, l.total_cents, l.cost_cents,
                       (SELECT so.operation_id FROM sale_line_stock_operation so WHERE so.sale_line_id = l.id) AS stock_operation_id,
                       coalesce((SELECT sum(rl.quantity) FROM sale_return_line rl WHERE rl.sale_line_id = l.id), 0) AS returned
                FROM sale_line l WHERE l.sale_id = ? ORDER BY l.position
                """,
                (row, index) -> {
                    var lineId = row.getObject("id", UUID.class);
                    return new ReturnableLine(
                            lineId, row.getObject("product_id", UUID.class), row.getObject("variant_id", UUID.class), row.getString("product_name"),
                            row.getLong("factor"), row.getLong("quantity"), row.getLong("base_quantity"), row.getLong("total_cents"), row.getLong("cost_cents"),
                            row.getLong("returned"), serialsOf(jdbc, lineId), row.getObject("stock_operation_id", UUID.class));
                },
                saleId);
    }

    @Override
    public Returned returnedSoFar(UUID businessId, UUID saleId) {
        return jdbc(businessId).queryForObject(
                "SELECT count(*) > 0 AS any, coalesce(sum(credit_cents), 0) AS credit, coalesce(sum(refund_cents), 0) AS refund FROM sale_return WHERE sale_id = ?",
                (row, index) -> new Returned(row.getBoolean("any"), row.getLong("credit"), row.getLong("refund")),
                saleId);
    }

    @Override
    public long nextReturnNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE sale_return_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The return counter is missing");
        }
        return number;
    }

    @Override
    public void insertReturn(UUID businessId, NewReturn value) {
        jdbc(businessId).update(
                """
                INSERT INTO sale_return (id, number, sale_id, branch_id, kind, reason, total_cents, credit_cents, refund_cents, refund_method, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                value.id(), value.number(), value.saleId(), value.branchId(), value.kind().name(), value.reason(), value.totalCents(), value.creditCents(),
                value.refundCents(), value.refundMethod() == null ? null : value.refundMethod().name(), value.recordedBy());
    }

    @Override
    public void insertReturnLine(
            UUID businessId, UUID returnId, UUID saleLineId, long quantity, long baseQuantity, long amountCents, ReturnDestination destination, List<String> serials) {
        var jdbc = jdbc(businessId);
        var lineId = jdbc.queryForObject(
                """
                INSERT INTO sale_return_line (return_id, sale_line_id, quantity, base_quantity, amount_cents, destination)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """,
                UUID.class,
                returnId, saleLineId, quantity, baseQuantity, amountCents, destination.name());
        for (var serial : serials) {
            jdbc.update("INSERT INTO sale_return_line_serial (return_line_id, serial) VALUES (?, ?)", lineId, serial);
        }
    }

    /** The customer's name is built only to show it, from its separate parts. */
    private static SaleCreditView creditOf(JdbcTemplate jdbc, UUID saleId) {
        return jdbc.query(
                """
                SELECT m.customer_id, m.amount_cents,
                       coalesce(c.trade_name, c.legal_name,
                                c.first_names || coalesce(' ' || c.paternal_surname, '') || coalesce(' ' || c.maternal_surname, '')) AS customer_name,
                       (SELECT sum(CASE WHEN x.type IN ('PAYMENT', 'RETURN') THEN -x.amount_cents ELSE x.amount_cents END)
                        FROM customer_credit_movement x
                        WHERE x.customer_id = m.customer_id AND (x.recorded_at, x.id) <= (m.recorded_at, m.id)) AS balance_after
                FROM customer_credit_movement m
                JOIN customer c ON c.id = m.customer_id
                WHERE m.sale_id = ? AND m.type = 'CHARGE'
                """,
                (row, index) -> new SaleCreditView(
                        row.getObject("customer_id", UUID.class), row.getString("customer_name"), row.getLong("amount_cents"), row.getLong("balance_after")),
                saleId).stream().findFirst().orElse(null);
    }

    private static List<String> serialsOf(JdbcTemplate jdbc, UUID lineId) {
        return jdbc.queryForList("SELECT serial FROM sale_line_serial WHERE sale_line_id = ? ORDER BY serial", String.class, lineId);
    }
}
