package com.businessplatform.inventory.adapter.out;

import com.businessplatform.inventory.SaleCatalog;
import com.businessplatform.inventory.domain.ProductRules;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSaleCatalog implements SaleCatalog {

    private static final int MAX_SERIALS_PER_VARIANT = 50;
    private static final String BRANCH_LOCATION = "(SELECT id FROM stock_location WHERE branch_id = ? AND is_default)";

    private final TenancyService tenancy;

    JdbcSaleCatalog(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    /** Stock of one variant in this branch. */
    private record VariantStock(UUID productId, UUID id, String name, String barcode, long available, long expired, LocalDate nearestExpiry, List<String> values) {}

    private record Base(
            UUID id, boolean service, String name, String brand, String lineName, Unit unit, Tracking tracking, boolean prescription,
            boolean controlled, Integer warrantyMonths, String compatibility) {}

    @Override
    public List<Item> search(UUID businessId, Query query) {
        var values = new ArrayList<Object>();
        var where = new StringBuilder("p.status = 'ACTIVE'");
        var text = query.text() == null ? "" : ProductRules.searchText(query.text(), null);
        var order = "p.search_text, p.id";
        if (!text.isEmpty()) {
            var words = Arrays.asList(text.split(" "));
            where.append(" AND ((").append(String.join(" AND ", Collections.nCopies(words.size(), "p.sale_search_text LIKE ? ESCAPE '\\'"))).append(")");
            words.forEach(word -> values.add("%" + escape(word) + "%"));
            where.append(" OR EXISTS (SELECT 1 FROM product_barcode c WHERE c.product_id = p.id AND c.code = ?))");
            values.add(query.text().strip());
            order = "CASE WHEN p.sale_search_text LIKE ? ESCAPE '\\' THEN 0 ELSE 1 END, " + order;
        }
        if (query.lineName() != null && !query.lineName().isBlank()) {
            where.append(" AND lower(pl.name) = lower(?)");
            values.add(query.lineName().strip());
        }
        if (query.brand() != null && !query.brand().isBlank()) {
            where.append(" AND lower(p.brand) = lower(?)");
            values.add(query.brand().strip());
        }
        // What the branch ran out of today is off the menu until tomorrow.
        where.append(" AND NOT EXISTS (SELECT 1 FROM sold_out_today so WHERE so.product_id = p.id AND so.branch_id = ? AND so.day = ?)");
        values.add(query.branchId());
        values.add(Date.valueOf(query.today()));
        if (!text.isEmpty()) {
            values.add(escape(text) + "%");
        }
        values.add(query.limit());
        var ids = jdbc(businessId).queryForList(
                "SELECT p.id FROM product p LEFT JOIN product_line pl ON pl.id = p.line_id WHERE %s ORDER BY %s LIMIT ?".formatted(where, order),
                UUID.class,
                values.toArray());
        return byIds(businessId, query.branchId(), ids, query.today());
    }

    @Override
    public List<Item> byIds(UUID businessId, UUID branchId, List<UUID> productIds, LocalDate today) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        var jdbc = jdbc(businessId);
        var marks = String.join(", ", Collections.nCopies(productIds.size(), "?"));
        var bases = bases(jdbc, productIds, marks);
        var stock = variantStock(jdbc, branchId, productIds, marks, today);
        var portions = portions(jdbc, branchId, productIds, marks, today);
        portions.forEach((dishId, available) -> stock.computeIfPresent(dishId, (key, variants) -> variants.stream()
                .map(item -> new VariantStock(item.productId(), item.id(), item.name(), item.barcode(), available, 0, null, item.values()))
                .toList()));
        var serials = serials(jdbc, branchId, productIds, marks);
        var presentations = presentations(jdbc, productIds, marks);
        var alternatives = alternatives(jdbc, branchId, productIds, marks, today);
        var axes = new HashMap<UUID, List<String>>();
        jdbc.query(
                "SELECT product_id, name FROM product_variant_axis WHERE product_id IN (%s) ORDER BY product_id, position".formatted(marks),
                row -> {
                    axes.computeIfAbsent(row.getObject("product_id", UUID.class), key -> new ArrayList<>()).add(row.getString("name"));
                },
                productIds.toArray());
        var moved = new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT product_id FROM stock_movement WHERE product_id IN (%s)".formatted(marks), UUID.class, productIds.toArray()));
        // A dish with no ingredients left is out of stock, never "never stocked".
        moved.addAll(portions.keySet());
        var items = new ArrayList<Item>();
        for (var id : productIds) {
            var base = bases.get(id);
            if (base != null) {
                items.add(toItem(
                        base, stock.getOrDefault(id, List.of()), serials, presentations.getOrDefault(id, List.of()), alternatives.getOrDefault(id, List.of()),
                        moved.contains(id), axes.getOrDefault(id, List.of())));
            }
        }
        return items;
    }

    private static Item toItem(
            Base base,
            List<VariantStock> stock,
            Map<UUID, List<String>> serials,
            List<Presentation> presentations,
            List<Alternative> alternatives,
            boolean moved,
            List<String> axes) {
        var available = stock.stream().mapToLong(VariantStock::available).sum();
        var expired = stock.stream().mapToLong(VariantStock::expired).sum();
        var nearest = stock.stream().map(VariantStock::nearestExpiry).filter(java.util.Objects::nonNull).min(LocalDate::compareTo).orElse(null);
        var availability = base.controlled() ? Availability.BLOCKED : availability(base.service(), available, expired, moved);
        var variants = stock.stream()
                .map(item -> new Variant(item.id(), item.name(), item.barcode(), item.available(), serials.getOrDefault(item.id(), List.of()), item.values()))
                .toList();
        var offered = availability == Availability.AVAILABLE || availability == Availability.SERVICE ? List.<Alternative>of() : alternatives;
        return new Item(
                base.id(), base.service(), base.name(), base.brand(), base.lineName(), base.unit(), base.tracking(), base.prescription(), base.warrantyMonths(),
                base.compatibility(), availability, available, nearest, variants, presentations, offered, axes);
    }

    private static Availability availability(boolean service, long available, long expired, boolean moved) {
        if (service) {
            return Availability.SERVICE;
        }
        if (available > 0) {
            return Availability.AVAILABLE;
        }
        if (expired > 0) {
            return Availability.EXPIRED;
        }
        return moved ? Availability.OUT_OF_STOCK : Availability.NEVER_STOCKED;
    }

    private static Map<UUID, Base> bases(JdbcTemplate jdbc, List<UUID> ids, String marks) {
        var result = new HashMap<UUID, Base>();
        jdbc.query(
                """
                SELECT p.id, p.kind, p.name, p.brand, pl.name AS line_name, p.unit, p.tracking, p.requires_prescription, p.controlled, p.warranty_months,
                       p.compatibility
                FROM product p LEFT JOIN product_line pl ON pl.id = p.line_id
                WHERE p.id IN (%s) AND p.status = 'ACTIVE'
                """.formatted(marks),
                row -> {
                    var id = row.getObject("id", UUID.class);
                    result.put(id, new Base(
                            id, "SERVICE".equals(row.getString("kind")), row.getString("name"), row.getString("brand"), row.getString("line_name"),
                            Unit.valueOf(row.getString("unit")), Tracking.valueOf(row.getString("tracking")), row.getBoolean("requires_prescription"),
                            row.getBoolean("controlled"), row.getObject("warranty_months", Integer.class), row.getString("compatibility")));
                },
                ids.toArray());
        return result;
    }

    private static Map<UUID, List<VariantStock>> variantStock(JdbcTemplate jdbc, UUID branchId, List<UUID> ids, String marks, LocalDate today) {
        var day = Date.valueOf(today);
        var values = new ArrayList<Object>(List.of(day, day, day, branchId));
        values.addAll(ids);
        var result = new HashMap<UUID, List<VariantStock>>();
        jdbc.query(
                """
                SELECT v.product_id, v.id, v.name, v.axis_values,
                       (SELECT c.code FROM product_barcode c WHERE c.variant_id = v.id ORDER BY c.code LIMIT 1) AS barcode,
                       coalesce(sum(b.quantity) FILTER (WHERE l.id IS NULL OR l.expires_on IS NULL OR l.expires_on >= ?), 0) AS available,
                       coalesce(sum(b.quantity) FILTER (WHERE l.expires_on < ?), 0) AS expired,
                       min(l.expires_on) FILTER (WHERE b.quantity > 0 AND l.expires_on >= ?) AS nearest_expiry
                FROM product_variant v
                LEFT JOIN stock_balance b ON b.variant_id = v.id AND b.location_id = %s
                LEFT JOIN stock_lot l ON l.id = b.lot_id
                WHERE v.product_id IN (%s)
                GROUP BY v.product_id, v.id, v.name, v.axis_values, v.position
                ORDER BY v.position, v.id
                """.formatted(BRANCH_LOCATION, marks),
                row -> {
                    var productId = row.getObject("product_id", UUID.class);
                    result.computeIfAbsent(productId, key -> new ArrayList<>()).add(new VariantStock(
                            productId, row.getObject("id", UUID.class), row.getString("name"), row.getString("barcode"), row.getLong("available"),
                            row.getLong("expired"), row.getObject("nearest_expiry", LocalDate.class), JdbcProductStore.textList(row.getArray("axis_values"))));
                },
                values.toArray());
        return result;
    }

    /**
     * How much of each dish the branch's ingredients allow, in thousandths of the dish: the ingredient that runs out
     * first decides. Expired lots do not count.
     */
    private static Map<UUID, Long> portions(JdbcTemplate jdbc, UUID branchId, List<UUID> ids, String marks, LocalDate today) {
        var values = new ArrayList<Object>(List.of(Date.valueOf(today), branchId));
        values.addAll(ids);
        var result = new HashMap<UUID, Long>();
        jdbc.query(
                """
                SELECT r.product_id, min(floor(coalesce(s.available, 0) * 1000.0 / r.quantity))::bigint AS portions
                FROM recipe_line r
                LEFT JOIN (SELECT b.variant_id,
                                  sum(b.quantity) FILTER (WHERE l.id IS NULL OR l.expires_on IS NULL OR l.expires_on >= ?) AS available
                           FROM stock_balance b LEFT JOIN stock_lot l ON l.id = b.lot_id
                           WHERE b.location_id = %s
                           GROUP BY b.variant_id) s ON s.variant_id = r.variant_id
                WHERE r.product_id IN (%s)
                GROUP BY r.product_id
                """.formatted(BRANCH_LOCATION, marks),
                row -> {
                    result.put(row.getObject("product_id", UUID.class), Math.max(0, row.getLong("portions")));
                },
                values.toArray());
        return result;
    }

    private static Map<UUID, List<String>> serials(JdbcTemplate jdbc, UUID branchId, List<UUID> ids, String marks) {
        var values = new ArrayList<Object>(List.of(branchId));
        values.addAll(ids);
        var result = new HashMap<UUID, List<String>>();
        jdbc.query(
                "SELECT variant_id, serial FROM stock_serial WHERE status = 'IN_STOCK' AND location_id = %s AND product_id IN (%s) ORDER BY serial"
                        .formatted(BRANCH_LOCATION, marks),
                row -> {
                    var list = result.computeIfAbsent(row.getObject("variant_id", UUID.class), key -> new ArrayList<>());
                    if (list.size() < MAX_SERIALS_PER_VARIANT) {
                        list.add(row.getString("serial"));
                    }
                },
                values.toArray());
        return result;
    }

    private static Map<UUID, List<Presentation>> presentations(JdbcTemplate jdbc, List<UUID> ids, String marks) {
        var result = new HashMap<UUID, List<Presentation>>();
        jdbc.query(
                """
                SELECT p.product_id, p.id, p.name, p.factor, p.price_cents,
                       (SELECT c.code FROM product_barcode c WHERE c.presentation_id = p.id ORDER BY c.code LIMIT 1) AS barcode
                FROM product_presentation p
                WHERE p.product_id IN (%s)
                ORDER BY p.position, p.id
                """.formatted(marks),
                row -> {
                    result.computeIfAbsent(row.getObject("product_id", UUID.class), key -> new ArrayList<>()).add(new Presentation(
                            row.getObject("id", UUID.class), row.getString("name"), row.getLong("factor"), row.getLong("price_cents"), row.getString("barcode")));
                },
                ids.toArray());
        return result;
    }

    /** Only what can really be sold today is worth suggesting. */
    private static Map<UUID, List<Alternative>> alternatives(JdbcTemplate jdbc, UUID branchId, List<UUID> ids, String marks, LocalDate today) {
        var values = new ArrayList<Object>(List.of(branchId, Date.valueOf(today)));
        values.addAll(ids);
        var result = new HashMap<UUID, List<Alternative>>();
        jdbc.query(
                """
                SELECT a.product_id, p.id, p.name, p.brand, a.position, sum(b.quantity) AS available
                FROM product_alternative a
                JOIN product p ON p.id = a.alternative_id AND p.status = 'ACTIVE' AND NOT p.controlled
                JOIN stock_balance b ON b.product_id = p.id AND b.location_id = %s
                LEFT JOIN stock_lot l ON l.id = b.lot_id
                WHERE (l.id IS NULL OR l.expires_on IS NULL OR l.expires_on >= ?) AND a.product_id IN (%s)
                GROUP BY a.product_id, p.id, p.name, p.brand, a.position
                HAVING sum(b.quantity) > 0
                ORDER BY a.position
                """.formatted(BRANCH_LOCATION, marks),
                row -> {
                    result.computeIfAbsent(row.getObject("product_id", UUID.class), key -> new ArrayList<>()).add(new Alternative(
                            row.getObject("id", UUID.class), row.getString("name"), row.getString("brand"), row.getLong("available")));
                },
                values.toArray());
        return result;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
