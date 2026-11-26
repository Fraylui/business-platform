package com.businessplatform.inventory.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.ProductStore;
import com.businessplatform.inventory.domain.InventoryModels.Attention;
import com.businessplatform.inventory.domain.InventoryModels.InventorySummary;
import com.businessplatform.inventory.domain.InventoryModels.LotView;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.PresentationView;
import com.businessplatform.inventory.domain.InventoryModels.ProductDetail;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.ProductPage;
import com.businessplatform.inventory.domain.InventoryModels.ProductQuery;
import com.businessplatform.inventory.domain.InventoryModels.ProductSort;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InventoryModels.ProductSummary;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.SerialView;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.InventoryModels.VariantDraft;
import com.businessplatform.inventory.domain.InventoryModels.VariantView;
import com.businessplatform.inventory.domain.ProductRules;
import com.businessplatform.tenancy.TenancyService;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProductStore implements ProductStore {

    private static final int MAXIMUM_SEARCH_WORDS = 6;

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcProductStore(TenancyService tenancy, AuditLog audit) {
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
    public Set<String> activeSearchTexts(UUID businessId, Collection<String> searchTexts) {
        if (searchTexts.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbc(businessId).queryForList(
                "SELECT search_text FROM product WHERE status = 'ACTIVE' AND search_text = ANY (?)", String.class, (Object) searchTexts.toArray(String[]::new)));
    }

    @Override
    public Set<String> takenBarcodes(UUID businessId, Collection<String> barcodes) {
        if (barcodes.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbc(businessId).queryForList(
                "SELECT code FROM product_barcode WHERE code = ANY (?)", String.class, (Object) barcodes.toArray(String[]::new)));
    }

    @Override
    public UUID insert(UUID businessId, ProductDraft draft) {
        try {
            return jdbc(businessId).queryForObject(
                    """
                    INSERT INTO product (kind, name, brand, search_text, line_id, unit, tracking, serial_kind, minimum_stock,
                                         warranty_months, compatibility, requires_prescription, controlled)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                    """,
                    UUID.class,
                    draft.kind().name(),
                    draft.name(),
                    draft.brand(),
                    ProductRules.searchText(draft.name(), draft.brand()),
                    lineId(businessId, draft.lineName()),
                    draft.unit().name(),
                    draft.tracking().name(),
                    draft.serialKind() == null ? null : draft.serialKind().name(),
                    draft.minimumStock(),
                    draft.warrantyMonths(),
                    draft.compatibility(),
                    draft.requiresPrescription(),
                    draft.controlled());
        } catch (DuplicateKeyException exception) {
            throw nameTaken();
        }
    }

    @Override
    public void update(UUID businessId, UUID productId, ProductDraft draft) {
        try {
            jdbc(businessId).update(
                    """
                    UPDATE product SET kind = ?, name = ?, brand = ?, search_text = ?, line_id = ?, unit = ?, tracking = ?, serial_kind = ?,
                                       minimum_stock = ?, warranty_months = ?, compatibility = ?, requires_prescription = ?,
                                       controlled = ?, version = version + 1, updated_at = now()
                    WHERE id = ?
                    """,
                    draft.kind().name(),
                    draft.name(),
                    draft.brand(),
                    ProductRules.searchText(draft.name(), draft.brand()),
                    lineId(businessId, draft.lineName()),
                    draft.unit().name(),
                    draft.tracking().name(),
                    draft.serialKind() == null ? null : draft.serialKind().name(),
                    draft.minimumStock(),
                    draft.warrantyMonths(),
                    draft.compatibility(),
                    draft.requiresPrescription(),
                    draft.controlled(),
                    productId);
        } catch (DuplicateKeyException exception) {
            throw nameTaken();
        }
    }

    private UUID lineId(UUID businessId, String lineName) {
        if (lineName == null) {
            return null;
        }
        var jdbc = jdbc(businessId);
        jdbc.update("INSERT INTO product_line (name) VALUES (?) ON CONFLICT (lower(name)) DO NOTHING", lineName);
        return jdbc.queryForObject("SELECT id FROM product_line WHERE lower(name) = lower(?)", UUID.class, lineName);
    }

    @Override
    public void replaceVariants(UUID businessId, UUID productId, List<String> axes, List<VariantDraft> variants) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM product_variant_axis WHERE product_id = ?", productId);
        for (var position = 0; position < axes.size(); position++) {
            jdbc.update("INSERT INTO product_variant_axis (product_id, position, name) VALUES (?, ?, ?)", productId, position, axes.get(position));
        }
        var keptIds = variants.stream().map(VariantDraft::id).filter(java.util.Objects::nonNull).toList();
        jdbc.update("DELETE FROM product_barcode WHERE product_id = ? AND variant_id IS NOT NULL", productId);
        jdbc.update("UPDATE product_variant SET is_default = false WHERE product_id = ?", productId);
        for (var variant : jdbc.queryForList("SELECT id FROM product_variant WHERE product_id = ?", UUID.class, productId)) {
            if (!keptIds.contains(variant)) {
                jdbc.update("DELETE FROM product_variant WHERE id = ?", variant);
            }
        }
        for (var position = 0; position < variants.size(); position++) {
            var variant = variants.get(position);
            UUID variantId;
            if (variant.id() == null) {
                variantId = jdbc.queryForObject(
                        "INSERT INTO product_variant (product_id, name, is_default, position, axis_values) VALUES (?, ?, ?, ?, ?) RETURNING id",
                        UUID.class, productId, variant.name(), position == 0, position, valuesOf(variant));
            } else {
                variantId = variant.id();
                jdbc.update(
                        "UPDATE product_variant SET name = ?, is_default = ?, position = ?, axis_values = ? WHERE id = ?",
                        variant.name(), position == 0, position, valuesOf(variant), variantId);
            }
            if (variant.barcode() != null) {
                insertBarcode(jdbc, variant.barcode(), productId, variantId, null);
            }
        }
    }

    private static String[] valuesOf(VariantDraft variant) {
        return variant.values() == null ? null : variant.values().toArray(String[]::new);
    }

    @Override
    public void replacePresentations(UUID businessId, UUID productId, List<PresentationDraft> presentations) {
        var jdbc = jdbc(businessId);
        var keptIds = presentations.stream().map(PresentationDraft::id).filter(java.util.Objects::nonNull).toList();
        jdbc.update("DELETE FROM product_barcode WHERE product_id = ? AND presentation_id IS NOT NULL", productId);
        jdbc.update("UPDATE product_presentation SET is_default = false WHERE product_id = ?", productId);
        for (var presentation : jdbc.queryForList("SELECT id FROM product_presentation WHERE product_id = ?", UUID.class, productId)) {
            if (!keptIds.contains(presentation)) {
                jdbc.update("DELETE FROM product_presentation WHERE id = ?", presentation);
            }
        }
        for (var position = 0; position < presentations.size(); position++) {
            var item = presentations.get(position);
            UUID presentationId;
            if (item.id() == null) {
                presentationId = jdbc.queryForObject(
                        "INSERT INTO product_presentation (product_id, name, factor, price_cents, is_default, position) VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
                        UUID.class, productId, item.name(), item.factor(), item.priceCents(), position == 0, position);
            } else {
                presentationId = item.id();
                jdbc.update(
                        "UPDATE product_presentation SET name = ?, factor = ?, price_cents = ?, is_default = ?, position = ? WHERE id = ?",
                        item.name(), item.factor(), item.priceCents(), position == 0, position, presentationId);
            }
            if (item.barcode() != null) {
                insertBarcode(jdbc, item.barcode(), productId, null, presentationId);
            }
        }
    }

    @Override
    public long nextInternalBarcodeNumber(UUID businessId) {
        return jdbc(businessId).queryForObject("SELECT nextval('internal_barcode_seq')", Long.class);
    }

    @Override
    public boolean addVariantBarcodeIfFree(UUID businessId, String code, UUID productId, UUID variantId) {
        return jdbc(businessId).update(
                "INSERT INTO product_barcode (code, product_id, variant_id) VALUES (?, ?, ?) ON CONFLICT (code) DO NOTHING",
                code, productId, variantId) == 1;
    }

    @Override
    public void touch(UUID businessId, UUID productId) {
        jdbc(businessId).update("UPDATE product SET version = version + 1, updated_at = now() WHERE id = ?", productId);
    }

    private static void insertBarcode(JdbcTemplate jdbc, String code, UUID productId, UUID variantId, UUID presentationId) {
        try {
            jdbc.update(
                    "INSERT INTO product_barcode (code, product_id, variant_id, presentation_id) VALUES (?, ?, ?, ?)",
                    code, productId, variantId, presentationId);
        } catch (DuplicateKeyException exception) {
            throw new DomainException(Kind.CONFLICT, "BARCODE_TAKEN", "El código %s ya pertenece a otro producto.".formatted(code));
        }
    }

    @Override
    public void recordPriceChange(UUID businessId, UUID productId, String presentationName, Long oldPriceCents, long newPriceCents, UUID actorId) {
        jdbc(businessId).update(
                "INSERT INTO product_price_change (product_id, presentation_name, old_price_cents, new_price_cents, actor_id) VALUES (?, ?, ?, ?, ?)",
                productId, presentationName, oldPriceCents, newPriceCents, actorId);
    }

    @Override
    public boolean lock(UUID businessId, UUID productId) {
        return !jdbc(businessId).queryForList("SELECT id FROM product WHERE id = ? FOR UPDATE", UUID.class, productId).isEmpty();
    }

    @Override
    public boolean variantHasHistory(UUID businessId, UUID variantId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM stock_movement WHERE variant_id = ?)", Boolean.class, variantId));
    }

    @Override
    public void changeStatus(UUID businessId, UUID productId, ProductStatus status) {
        try {
            jdbc(businessId).update("UPDATE product SET status = ?, version = version + 1, updated_at = now() WHERE id = ?", status.name(), productId);
        } catch (DuplicateKeyException exception) {
            throw nameTaken();
        }
    }

    @Override
    public Optional<ProductDetail> find(UUID businessId, UUID productId, BranchView branches) {
        var jdbc = jdbc(businessId);
        var filter = branchFilter(branches);
        var barcodes = new HashMap<UUID, String>();
        jdbc.query("SELECT code, variant_id, presentation_id FROM product_barcode WHERE product_id = ?", row -> {
            var target = row.getObject("variant_id", UUID.class);
            barcodes.put(target != null ? target : row.getObject("presentation_id", UUID.class), row.getString("code"));
        }, productId);
        var variantStock = new HashMap<UUID, Long>();
        jdbc.query(
                """
                SELECT b.variant_id, sum(b.quantity) AS quantity
                FROM stock_balance b JOIN stock_location sl ON sl.id = b.location_id
                WHERE b.product_id = ? AND %s GROUP BY b.variant_id
                """.formatted(filter.sql()),
                row -> {
                    variantStock.put(row.getObject("variant_id", UUID.class), row.getLong("quantity"));
                },
                concat(new Object[] {productId}, filter.values()));
        var variants = jdbc.query(
                "SELECT id, name, axis_values FROM product_variant WHERE product_id = ? ORDER BY position",
                (row, index) -> {
                    var id = row.getObject("id", UUID.class);
                    return new VariantView(id, row.getString("name"), barcodes.get(id), variantStock.getOrDefault(id, 0L), textList(row.getArray("axis_values")));
                },
                productId);
        var axes = jdbc.queryForList("SELECT name FROM product_variant_axis WHERE product_id = ? ORDER BY position", String.class, productId);
        var presentations = jdbc.query(
                "SELECT id, name, factor, price_cents FROM product_presentation WHERE product_id = ? ORDER BY position",
                (row, index) -> {
                    var id = row.getObject("id", UUID.class);
                    return new PresentationView(id, row.getString("name"), row.getLong("factor"), row.getLong("price_cents"), barcodes.get(id));
                },
                productId);
        var lots = jdbc.query(
                """
                SELECT l.id, l.code, l.expires_on, sum(b.quantity) AS quantity
                FROM stock_lot l
                JOIN stock_balance b ON b.lot_id = l.id
                JOIN stock_location sl ON sl.id = b.location_id
                WHERE l.product_id = ? AND b.quantity > 0 AND %s
                GROUP BY l.id, l.code, l.expires_on
                ORDER BY l.expires_on NULLS LAST, l.code
                """.formatted(filter.sql()),
                (row, index) -> new LotView(
                        row.getObject("id", UUID.class), row.getString("code"), row.getObject("expires_on", LocalDate.class), row.getLong("quantity")),
                concat(new Object[] {productId}, filter.values()));
        var serials = jdbc.query(
                """
                SELECT s.id, s.variant_id, s.serial
                FROM stock_serial s JOIN stock_location sl ON sl.id = s.location_id
                WHERE s.product_id = ? AND s.status = 'IN_STOCK' AND %s
                ORDER BY s.serial
                """.formatted(filter.sql()),
                (row, index) -> new SerialView(row.getObject("id", UUID.class), row.getObject("variant_id", UUID.class), row.getString("serial")),
                concat(new Object[] {productId}, filter.values()));
        var totals = jdbc.queryForMap(
                """
                SELECT coalesce(sum(b.quantity), 0) AS quantity, coalesce(sum(b.value_cents), 0) AS value_cents
                FROM stock_balance b JOIN stock_location sl ON sl.id = b.location_id
                WHERE b.product_id = ? AND %s
                """.formatted(filter.sql()),
                concat(new Object[] {productId}, filter.values()));
        return jdbc.query(
                        """
                        SELECT p.*, pl.name AS line_name, EXISTS (SELECT 1 FROM stock_movement m WHERE m.product_id = p.id) AS has_movements
                        FROM product p LEFT JOIN product_line pl ON pl.id = p.line_id
                        WHERE p.id = ?
                        """,
                        (row, index) -> new ProductDetail(
                                row.getObject("id", UUID.class),
                                row.getInt("version"),
                                ProductKind.valueOf(row.getString("kind")),
                                row.getString("name"),
                                row.getString("brand"),
                                row.getString("line_name"),
                                StockUnit.valueOf(row.getString("unit")),
                                Tracking.valueOf(row.getString("tracking")),
                                row.getString("serial_kind") == null ? null : SerialKind.valueOf(row.getString("serial_kind")),
                                ProductStatus.valueOf(row.getString("status")),
                                row.getLong("minimum_stock"),
                                row.getObject("warranty_months", Integer.class),
                                row.getString("compatibility"),
                                row.getBoolean("requires_prescription"),
                                row.getBoolean("controlled"),
                                row.getBoolean("has_movements"),
                                ((Number) totals.get("quantity")).longValue(),
                                ((Number) totals.get("value_cents")).longValue(),
                                variants,
                                presentations,
                                lots,
                                serials,
                                axes,
                                inTransit(jdbc, productId, branches)),
                        productId)
                .stream()
                .findFirst();
    }

    @Override
    public ProductPage search(UUID businessId, ProductQuery query, BranchView branches, LocalDate expiringBy, boolean includeValue) {
        var filter = branchFilter(branches);
        var values = new ArrayList<Object>(List.of(filter.values()));
        values.add(query.status().name());
        var where = new StringBuilder("p.status = ?");
        appendSearch(where, values, query.search());
        if (query.attention() == Attention.LOW_STOCK) {
            where.append(" AND p.kind = 'PRODUCT' AND p.minimum_stock > 0 AND coalesce(s.quantity, 0) <= p.minimum_stock");
        } else if (query.attention() == Attention.EXPIRING) {
            where.append(" AND s.nearest_expiry <= ?");
            values.add(Date.valueOf(expiringBy));
        }
        var order = SortOrder.of(query.sort());
        if (query.cursor() != null && !query.cursor().isBlank()) {
            var cursor = decodeCursor(query.cursor(), query.sort());
            where.append(" AND (").append(order.key()).append(", p.id) ").append(order.after()).append(" (?, ?)");
            values.add(order.numeric() ? (Object) Long.parseLong(cursor[0]) : cursor[0]);
            values.add(UUID.fromString(cursor[1]));
        }
        values.add(query.limit() + 1);
        var rows = jdbc(businessId).query(
                """
                WITH s AS (
                    SELECT b.product_id, sum(b.quantity) AS quantity, sum(b.value_cents) AS value_cents,
                           min(l.expires_on) FILTER (WHERE b.quantity > 0) AS nearest_expiry
                    FROM stock_balance b
                    JOIN stock_location sl ON sl.id = b.location_id
                    LEFT JOIN stock_lot l ON l.id = b.lot_id
                    WHERE %s
                    GROUP BY b.product_id
                )
                SELECT p.id, p.kind, p.name, p.brand, p.unit, p.tracking, p.status, p.minimum_stock, p.search_text, pl.name AS line_name,
                       pr.name AS presentation_name, pr.price_cents,
                       coalesce(s.quantity, 0) AS stock, coalesce(s.value_cents, 0) AS stock_value, s.nearest_expiry
                FROM product p
                JOIN product_presentation pr ON pr.product_id = p.id AND pr.is_default
                LEFT JOIN product_line pl ON pl.id = p.line_id
                LEFT JOIN s ON s.product_id = p.id
                WHERE %s
                ORDER BY %s, p.id %s
                LIMIT ?
                """.formatted(filter.sql(), where, order.key() + " " + order.direction(), order.direction()),
                (row, index) -> new SearchRow(
                        row.getString("search_text"),
                        toSummary(row, expiringBy, includeValue)),
                values.toArray());
        var hasMore = rows.size() > query.limit();
        var page = hasMore ? rows.subList(0, query.limit()) : rows;
        var next = hasMore ? encodeCursor(query.sort(), order.keyOf(page.getLast()), page.getLast().summary().id()) : null;
        return new ProductPage(page.stream().map(SearchRow::summary).toList(), next);
    }

    private record SearchRow(String searchText, ProductSummary summary) {}

    /** How each order reads the list and where the next page starts. Ids break ties so pages never repeat or skip. */
    private record SortOrder(String key, String direction, boolean numeric) {

        /** Services have no stock, so the stock orders place them after every product instead of first. */
        private static final String STOCK_KEY = "CASE WHEN p.kind = 'SERVICE' THEN %d ELSE coalesce(s.quantity, 0) END";
        private static final long SERVICE_LAST_RISING = Long.MAX_VALUE;
        private static final long SERVICE_LAST_FALLING = -Long.MAX_VALUE;

        static SortOrder of(ProductSort sort) {
            return switch (sort) {
                case NAME -> new SortOrder("p.search_text", "ASC", false);
                case PRICE_HIGH -> new SortOrder("pr.price_cents", "DESC", true);
                case PRICE_LOW -> new SortOrder("pr.price_cents", "ASC", true);
                case STOCK_LOW -> new SortOrder(STOCK_KEY.formatted(SERVICE_LAST_RISING), "ASC", true);
                case STOCK_HIGH -> new SortOrder(STOCK_KEY.formatted(SERVICE_LAST_FALLING), "DESC", true);
            };
        }

        String after() {
            return "ASC".equals(direction) ? ">" : "<";
        }

        String keyOf(SearchRow row) {
            return switch (key) {
                case "pr.price_cents" -> Long.toString(row.summary().priceCents());
                default -> numeric ? Long.toString(stockKey(row.summary())) : row.searchText();
            };
        }

        private long stockKey(ProductSummary summary) {
            if (summary.kind() != ProductKind.SERVICE) return summary.stock();
            return "ASC".equals(direction) ? SERVICE_LAST_RISING : SERVICE_LAST_FALLING;
        }
    }

    private static ProductSummary toSummary(java.sql.ResultSet row, LocalDate expiringBy, boolean includeValue) throws java.sql.SQLException {
        var stock = row.getLong("stock");
        var minimum = row.getLong("minimum_stock");
        var expiry = row.getObject("nearest_expiry", LocalDate.class);
        var kind = ProductKind.valueOf(row.getString("kind"));
        return new ProductSummary(
                row.getObject("id", UUID.class),
                kind,
                row.getString("name"),
                row.getString("brand"),
                row.getString("line_name"),
                StockUnit.valueOf(row.getString("unit")),
                Tracking.valueOf(row.getString("tracking")),
                ProductStatus.valueOf(row.getString("status")),
                row.getString("presentation_name"),
                row.getLong("price_cents"),
                stock,
                minimum,
                kind == ProductKind.PRODUCT && minimum > 0 && stock <= minimum,
                expiry,
                expiry != null && !expiry.isAfter(expiringBy),
                includeValue ? row.getLong("stock_value") : null);
    }

    /** Every word must appear in the name or brand; an exact barcode also finds the product. */
    private static void appendSearch(StringBuilder where, List<Object> values, String search) {
        if (search == null || search.isBlank()) {
            return;
        }
        where.append(" AND (EXISTS (SELECT 1 FROM product_barcode bc WHERE bc.product_id = p.id AND lower(bc.code) = ?) OR (TRUE");
        values.add(search);
        var words = search.split(" ");
        for (var index = 0; index < Math.min(words.length, MAXIMUM_SEARCH_WORDS); index++) {
            where.append(" AND p.search_text LIKE ? ESCAPE '\\'");
            values.add("%" + words[index].replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        where.append("))");
    }

    @Override
    public InventorySummary summary(UUID businessId, BranchView branches, LocalDate today, boolean includeValue) {
        var days = expiryAlertDays(businessId);
        var filter = branchFilter(branches);
        var values = new ArrayList<Object>(List.of(filter.values()));
        values.add(Date.valueOf(today.plusDays(days)));
        return jdbc(businessId).queryForObject(
                """
                WITH s AS (
                    SELECT b.product_id, sum(b.quantity) AS quantity, sum(b.value_cents) AS value_cents,
                           min(l.expires_on) FILTER (WHERE b.quantity > 0) AS nearest_expiry
                    FROM stock_balance b
                    JOIN stock_location sl ON sl.id = b.location_id
                    LEFT JOIN stock_lot l ON l.id = b.lot_id
                    WHERE %s
                    GROUP BY b.product_id
                )
                SELECT count(*) AS products,
                       count(*) FILTER (WHERE p.kind = 'PRODUCT' AND p.minimum_stock > 0 AND coalesce(s.quantity, 0) <= p.minimum_stock) AS low_stock,
                       count(*) FILTER (WHERE s.nearest_expiry <= ?) AS expiring,
                       coalesce(sum(s.value_cents), 0) AS stock_value
                FROM product p LEFT JOIN s ON s.product_id = p.id
                WHERE p.status = 'ACTIVE'
                """.formatted(filter.sql()),
                (row, index) -> new InventorySummary(
                        row.getLong("products"), row.getLong("low_stock"), row.getLong("expiring"), days, includeValue ? row.getLong("stock_value") : null),
                values.toArray());
    }

    @Override
    public List<String> lines(UUID businessId) {
        return jdbc(businessId).queryForList("SELECT name FROM product_line ORDER BY lower(name)", String.class);
    }

    @Override
    public int expiryAlertDays(UUID businessId) {
        var days = jdbc(businessId).queryForObject("SELECT expiry_alert_days FROM inventory_setting", Integer.class);
        return days == null ? 90 : days;
    }

    @Override
    public void changeExpiryAlertDays(UUID businessId, int days) {
        jdbc(businessId).update("UPDATE inventory_setting SET expiry_alert_days = ?", days);
    }

    @Override
    public void recordEvent(UUID businessId, UUID actorId, String action, UUID productId) {
        audit.recordByUser(jdbc(businessId), actorId, action, "product", productId.toString());
    }

    private record BranchFilter(String sql, Object[] values) {}

    /** What travels to or from the branches shown, in thousandths of the base unit. */
    private static long inTransit(JdbcTemplate jdbc, UUID productId, BranchView branches) {
        var reach = branches.all() ? "TRUE" : branches.branchIds().isEmpty() ? "FALSE"
                : "(t.from_branch_id = ANY (?) OR t.to_branch_id = ANY (?))";
        var values = new ArrayList<Object>(List.of(productId));
        if (!branches.all() && !branches.branchIds().isEmpty()) {
            var ids = branches.branchIds().toArray(UUID[]::new);
            values.add(ids);
            values.add(ids);
        }
        var total = jdbc.queryForObject(
                """
                SELECT coalesce(sum(l.base_quantity), 0) FROM stock_transfer_line l JOIN stock_transfer t ON t.id = l.transfer_id
                WHERE l.product_id = ? AND t.status = 'IN_TRANSIT' AND %s
                """.formatted(reach),
                Long.class, values.toArray());
        return total == null ? 0 : total;
    }

    private static BranchFilter branchFilter(BranchView branches) {
        if (branches.all()) {
            return new BranchFilter("TRUE", new Object[0]);
        }
        if (branches.branchIds().isEmpty()) {
            return new BranchFilter("FALSE", new Object[0]);
        }
        var marks = String.join(", ", java.util.Collections.nCopies(branches.branchIds().size(), "?"));
        return new BranchFilter("sl.branch_id IN (" + marks + ")", branches.branchIds().toArray());
    }

    private static Object[] concat(Object[] first, Object[] second) {
        var joined = new Object[first.length + second.length];
        System.arraycopy(first, 0, joined, 0, first.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }

    private static String encodeCursor(ProductSort sort, String key, UUID id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((sort.name() + "\n" + key + "\n" + id).getBytes(StandardCharsets.UTF_8));
    }

    /** A page continues only the order it came from; a cursor from another order would skip or repeat products. */
    private static String[] decodeCursor(String cursor, ProductSort sort) {
        try {
            var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\n", 3);
            if (parts.length != 3 || !sort.name().equals(parts[0])) throw new IllegalArgumentException("another order");
            UUID.fromString(parts[2]);
            if (SortOrder.of(sort).numeric()) Long.parseLong(parts[1]);
            return new String[] {parts[1], parts[2]};
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException exception) {
            throw new DomainException(Kind.INVALID, "INVALID_CURSOR", "Vuelve a cargar la lista.");
        }
    }

    private static DomainException nameTaken() {
        return new DomainException(Kind.CONFLICT, "PRODUCT_NAME_TAKEN", "Ya tienes un producto con ese nombre y marca.");
    }

    /** A text array from the database as a list, or null when there is none. */
    static List<String> textList(java.sql.Array array) throws java.sql.SQLException {
        return array == null ? null : List.of((String[]) array.getArray());
    }
}
