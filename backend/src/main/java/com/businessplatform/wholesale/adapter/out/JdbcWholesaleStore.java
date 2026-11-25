package com.businessplatform.wholesale.adapter.out;

import com.businessplatform.tenancy.TenancyService;
import com.businessplatform.wholesale.application.port.WholesaleStore;
import com.businessplatform.wholesale.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.WholesalePricing.WholesaleSnapshot;
import com.businessplatform.wholesale.WholesaleModels.PriceTier;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWholesaleStore implements WholesaleStore {

    private final TenancyService tenancy;

    JdbcWholesaleStore(TenancyService tenancy) {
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
    public boolean enabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'WHOLESALE')", Boolean.class));
    }

    @Override
    public Optional<PresentationPrice> presentationOf(UUID businessId, UUID productId, UUID presentationId) {
        return jdbc(businessId).query(
                        "SELECT product_id, id, price_cents FROM product_presentation WHERE id = ? AND product_id = ?",
                        (row, i) -> new PresentationPrice(row.getObject("product_id", UUID.class), row.getObject("id", UUID.class), row.getLong("price_cents")),
                        presentationId, productId)
                .stream().findFirst();
    }

    @Override
    public Map<UUID, PresentationPrice> presentations(UUID businessId, Collection<UUID> presentationIds) {
        var found = new HashMap<UUID, PresentationPrice>();
        if (presentationIds.isEmpty()) {
            return found;
        }
        jdbc(businessId).query(
                "SELECT product_id, id, price_cents FROM product_presentation WHERE id = ANY (?)",
                row -> {
                    var price = new PresentationPrice(row.getObject("product_id", UUID.class), row.getObject("id", UUID.class), row.getLong("price_cents"));
                    found.put(price.presentationId(), price);
                },
                (Object) presentationIds.toArray(UUID[]::new));
        return found;
    }

    @Override
    public List<PresentationTiers> tiersOfProduct(UUID businessId, UUID productId) {
        var byPresentation = new LinkedHashMap<UUID, PresentationTiers>();
        jdbc(businessId).query(
                """
                SELECT p.id, p.name, p.price_cents, t.min_quantity, t.price_cents AS tier_price
                FROM product_presentation p
                LEFT JOIN presentation_price_tier t ON t.presentation_id = p.id
                WHERE p.product_id = ?
                ORDER BY p.position, p.name, t.min_quantity
                """,
                row -> {
                    var id = row.getObject("id", UUID.class);
                    var name = row.getString("name");
                    var price = row.getLong("price_cents");
                    var entry = byPresentation.computeIfAbsent(id, key -> new PresentationTiers(key, name, price, new ArrayList<>()));
                    var minQuantity = row.getObject("min_quantity", Long.class);
                    if (minQuantity != null) {
                        entry.tiers().add(new PriceTier(minQuantity, row.getLong("tier_price")));
                    }
                },
                productId);
        return List.copyOf(byPresentation.values());
    }

    @Override
    public void replaceTiers(UUID businessId, UUID presentationId, List<PriceTier> tiers) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM presentation_price_tier WHERE presentation_id = ?", presentationId);
        for (var tier : tiers) {
            jdbc.update("INSERT INTO presentation_price_tier (presentation_id, min_quantity, price_cents) VALUES (?, ?, ?)",
                    presentationId, tier.minQuantity(), tier.priceCents());
        }
    }

    @Override
    public List<TypeView> types(UUID businessId) {
        var jdbc = jdbc(businessId);
        var prices = new HashMap<UUID, List<FixedPriceView>>();
        jdbc.query(
                """
                SELECT tp.customer_type_id, tp.presentation_id, p.product_id, pr.name AS product_name, p.name AS presentation_name,
                       p.price_cents AS normal_price, tp.price_cents
                FROM customer_type_price tp
                JOIN product_presentation p ON p.id = tp.presentation_id
                JOIN product pr ON pr.id = p.product_id
                ORDER BY pr.name, p.position
                """,
                row -> {
                    prices.computeIfAbsent(row.getObject("customer_type_id", UUID.class), key -> new ArrayList<>()).add(new FixedPriceView(
                            row.getObject("presentation_id", UUID.class), row.getObject("product_id", UUID.class), row.getString("product_name"),
                            row.getString("presentation_name"), row.getLong("normal_price"), row.getLong("price_cents")));
                });
        return jdbc.query(
                """
                SELECT t.id, t.name, t.percent_off, (SELECT count(*) FROM customer c WHERE c.customer_type_id = t.id) AS customers
                FROM customer_type t ORDER BY lower(t.name)
                """,
                (row, i) -> {
                    var id = row.getObject("id", UUID.class);
                    return new TypeView(id, row.getString("name"), row.getInt("percent_off"), List.copyOf(prices.getOrDefault(id, List.of())), row.getLong("customers"));
                });
    }

    @Override
    public int typeCount(UUID businessId) {
        var count = jdbc(businessId).queryForObject("SELECT count(*) FROM customer_type", Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public boolean typeExists(UUID businessId, UUID typeId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM customer_type WHERE id = ?)", Boolean.class, typeId));
    }

    @Override
    public Optional<UUID> insertType(UUID businessId, String name, int percentOff) {
        try {
            return Optional.ofNullable(jdbc(businessId).queryForObject(
                    "INSERT INTO customer_type (name, percent_off) VALUES (?, ?) RETURNING id", UUID.class, name, percentOff));
        } catch (DuplicateKeyException taken) {
            return Optional.empty();
        }
    }

    @Override
    public boolean updateType(UUID businessId, UUID typeId, String name, int percentOff) {
        try {
            jdbc(businessId).update("UPDATE customer_type SET name = ?, percent_off = ? WHERE id = ?", name, percentOff, typeId);
            return true;
        } catch (DuplicateKeyException taken) {
            return false;
        }
    }

    @Override
    public void replaceTypePrices(UUID businessId, UUID typeId, Map<UUID, Long> fixedPrices) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM customer_type_price WHERE customer_type_id = ?", typeId);
        fixedPrices.forEach((presentationId, price) -> jdbc.update(
                "INSERT INTO customer_type_price (customer_type_id, presentation_id, price_cents) VALUES (?, ?, ?)", typeId, presentationId, price));
    }

    @Override
    public boolean deleteType(UUID businessId, UUID typeId) {
        return jdbc(businessId).update("DELETE FROM customer_type WHERE id = ?", typeId) == 1;
    }

    @Override
    public List<PriceTier> tiers(UUID businessId, UUID presentationId) {
        return jdbc(businessId).query(
                "SELECT min_quantity, price_cents FROM presentation_price_tier WHERE presentation_id = ? ORDER BY min_quantity",
                (row, i) -> new PriceTier(row.getLong("min_quantity"), row.getLong("price_cents")),
                presentationId);
    }

    @Override
    public Optional<CustomerType> type(UUID businessId, UUID typeId) {
        var jdbc = jdbc(businessId);
        var fixed = new HashMap<UUID, Long>();
        jdbc.query("SELECT presentation_id, price_cents FROM customer_type_price WHERE customer_type_id = ?",
                row -> {
                    fixed.put(row.getObject("presentation_id", UUID.class), row.getLong("price_cents"));
                },
                typeId);
        return jdbc.query("SELECT id, name, percent_off FROM customer_type WHERE id = ?",
                        (row, i) -> new CustomerType(row.getObject("id", UUID.class), row.getString("name"), row.getInt("percent_off"), fixed),
                        typeId)
                .stream().findFirst();
    }

    @Override
    public Optional<CustomerRef> customer(UUID businessId, UUID customerId) {
        return jdbc(businessId).query("SELECT id, customer_type_id FROM customer WHERE id = ?",
                        (row, i) -> new CustomerRef(row.getObject("id", UUID.class), row.getObject("customer_type_id", UUID.class)),
                        customerId)
                .stream().findFirst();
    }

    @Override
    public boolean tierPriceEndedSince(UUID businessId, UUID presentationId, long priceCents, Instant since) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM wholesale_price_change
                    WHERE presentation_id = ? AND customer_type_id IS NULL AND price_cents = ? AND changed_at >= ?
                )
                """,
                Boolean.class, presentationId, priceCents, Timestamp.from(since)));
    }

    @Override
    public boolean typePriceEndedSince(UUID businessId, UUID typeId, UUID presentationId, long priceCents, Instant since) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM wholesale_price_change
                    WHERE presentation_id = ? AND customer_type_id = ? AND price_cents = ? AND changed_at >= ?
                )
                """,
                Boolean.class, presentationId, typeId, priceCents, Timestamp.from(since)));
    }

    @Override
    public List<Integer> typePercentsEndedSince(UUID businessId, UUID typeId, Instant since) {
        return jdbc(businessId).queryForList(
                "SELECT DISTINCT price_cents::integer FROM wholesale_price_change WHERE customer_type_id = ? AND presentation_id IS NULL AND changed_at >= ?",
                Integer.class, typeId, Timestamp.from(since));
    }

    @Override
    public void recordChange(UUID businessId, UUID productId, UUID presentationId, UUID typeId, Long minQuantity, long priceCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO wholesale_price_change (product_id, presentation_id, customer_type_id, min_quantity, price_cents, actor_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                productId, presentationId, typeId, minQuantity, priceCents, actorId);
    }

    @Override
    public WholesaleSnapshot snapshot(UUID businessId) {
        var jdbc = jdbc(businessId);
        var tiers = new LinkedHashMap<UUID, List<PriceTier>>();
        jdbc.query("SELECT presentation_id, min_quantity, price_cents FROM presentation_price_tier ORDER BY presentation_id, min_quantity",
                row -> {
                    tiers.computeIfAbsent(row.getObject("presentation_id", UUID.class), key -> new ArrayList<>())
                            .add(new PriceTier(row.getLong("min_quantity"), row.getLong("price_cents")));
                });
        var fixed = new HashMap<UUID, Map<UUID, Long>>();
        jdbc.query("SELECT customer_type_id, presentation_id, price_cents FROM customer_type_price",
                row -> {
                    fixed.computeIfAbsent(row.getObject("customer_type_id", UUID.class), key -> new HashMap<>())
                            .put(row.getObject("presentation_id", UUID.class), row.getLong("price_cents"));
                });
        var types = jdbc.query("SELECT id, name, percent_off FROM customer_type ORDER BY lower(name)", (row, i) -> {
            var id = row.getObject("id", UUID.class);
            return new CustomerType(id, row.getString("name"), row.getInt("percent_off"), fixed.getOrDefault(id, Map.of()));
        });
        var frozen = new LinkedHashMap<UUID, List<PriceTier>>();
        tiers.forEach((id, list) -> frozen.put(id, List.copyOf(list)));
        return new WholesaleSnapshot(frozen, types);
    }
}
