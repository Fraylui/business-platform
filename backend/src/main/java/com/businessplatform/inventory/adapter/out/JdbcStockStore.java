package com.businessplatform.inventory.adapter.out;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.application.port.ProductStore.BranchView;
import com.businessplatform.inventory.application.port.StockStore;
import com.businessplatform.inventory.domain.InventoryModels.MovementPage;
import com.businessplatform.inventory.domain.InventoryModels.MovementType;
import com.businessplatform.inventory.domain.InventoryModels.MovementView;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcStockStore implements StockStore {

    private final TenancyService tenancy;

    JdbcStockStore(TenancyService tenancy) {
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
    public BranchLevel branchLevel(UUID businessId, UUID productId, UUID branchId) {
        return jdbc(businessId).queryForObject(
                """
                SELECT p.minimum_stock,
                       COALESCE((SELECT sum(b.quantity) FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id
                                 WHERE b.product_id = p.id AND loc.branch_id = ?), 0) AS stock
                FROM product p WHERE p.id = ?
                """,
                (row, index) -> new BranchLevel(row.getLong("stock"), row.getLong("minimum_stock")),
                branchId, productId);
    }

    @Override
    public Optional<StockProduct> lockProduct(UUID businessId, UUID productId) {
        var jdbc = jdbc(businessId);
        var variants = jdbc.queryForList("SELECT id FROM product_variant WHERE product_id = ? ORDER BY position", UUID.class, productId);
        return jdbc.query(
                        "SELECT id, kind, tracking, serial_kind, status FROM product WHERE id = ? FOR UPDATE",
                        (row, index) -> new StockProduct(
                                row.getObject("id", UUID.class),
                                ProductKind.valueOf(row.getString("kind")),
                                Tracking.valueOf(row.getString("tracking")),
                                row.getString("serial_kind") == null ? null : SerialKind.valueOf(row.getString("serial_kind")),
                                ProductStatus.valueOf(row.getString("status")),
                                variants),
                        productId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean hadPriceSince(UUID businessId, UUID productId, String presentationName, long priceCents, Instant since) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM product_price_change
                    WHERE product_id = ? AND presentation_name = ? AND old_price_cents = ? AND changed_at >= ?
                )
                """,
                Boolean.class,
                productId, presentationName, priceCents, Timestamp.from(since)));
    }

    @Override
    public Optional<SaleStock.Sellable> lockSellable(UUID businessId, UUID productId) {
        var jdbc = jdbc(businessId);
        var locked = jdbc.query(
                "SELECT id, name, kind, unit, requires_prescription, controlled, status FROM product WHERE id = ? FOR UPDATE",
                (row, index) -> new SaleStock.Sellable(
                        row.getObject("id", UUID.class),
                        row.getString("name"),
                        ProductKind.valueOf(row.getString("kind")) == ProductKind.SERVICE,
                        StockUnit.valueOf(row.getString("unit")) == StockUnit.UNIT,
                        row.getBoolean("requires_prescription"),
                        row.getBoolean("controlled"),
                        ProductStatus.valueOf(row.getString("status")) == ProductStatus.ACTIVE,
                        List.of(),
                        List.of()),
                productId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        var variants = jdbc.query(
                "SELECT id, name FROM product_variant WHERE product_id = ? ORDER BY position, id",
                (row, index) -> new SaleStock.Variant(row.getObject("id", UUID.class), row.getString("name")),
                productId);
        var presentations = jdbc.query(
                "SELECT id, name, factor, price_cents FROM product_presentation WHERE product_id = ? ORDER BY position, id",
                (row, index) -> new SaleStock.Presentation(
                        row.getObject("id", UUID.class), row.getString("name"), row.getLong("factor"), row.getLong("price_cents")),
                productId);
        var product = locked.getFirst();
        return Optional.of(new SaleStock.Sellable(
                product.id(), product.name(), product.service(), product.wholeUnitsOnly(), product.requiresPrescription(), product.controlled(), product.active(),
                variants, presentations));
    }

    @Override
    public List<Balance> lockSellableLots(UUID businessId, UUID variantId, UUID locationId, LocalDate today) {
        return jdbc(businessId).query(
                """
                SELECT b.id, b.lot_id, b.quantity, b.value_cents
                FROM stock_balance b JOIN stock_lot l ON l.id = b.lot_id
                WHERE b.variant_id = ? AND b.location_id = ? AND b.quantity > 0
                  AND (l.expires_on IS NULL OR l.expires_on >= ?)
                ORDER BY l.expires_on NULLS LAST, l.code
                FOR UPDATE OF b
                """,
                (row, index) -> toBalance(row),
                variantId,
                locationId,
                Date.valueOf(today));
    }

    @Override
    public boolean hasExpiredStock(UUID businessId, UUID variantId, UUID locationId, LocalDate today) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM stock_balance b JOIN stock_lot l ON l.id = b.lot_id
                    WHERE b.variant_id = ? AND b.location_id = ? AND b.quantity > 0 AND l.expires_on < ?
                )
                """,
                Boolean.class,
                variantId,
                locationId,
                Date.valueOf(today)));
    }

    @Override
    public Optional<PresentationInfo> presentation(UUID businessId, UUID productId, UUID presentationId) {
        return jdbc(businessId).query(
                        """
                        SELECT pp.id, p.name AS product_name, pp.name, pp.factor, pp.price_cents
                        FROM product_presentation pp JOIN product p ON p.id = pp.product_id
                        WHERE pp.id = ? AND pp.product_id = ?
                        """,
                        (row, index) -> new PresentationInfo(
                                row.getObject("id", UUID.class), row.getString("product_name"), row.getString("name"), row.getLong("factor"),
                                row.getLong("price_cents")),
                        presentationId,
                        productId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean changePresentationPrice(UUID businessId, UUID productId, UUID presentationId, long seenPriceCents, long newPriceCents) {
        var jdbc = jdbc(businessId);
        var changed = jdbc.update(
                "UPDATE product_presentation SET price_cents = ? WHERE id = ? AND product_id = ? AND price_cents = ?",
                newPriceCents, presentationId, productId, seenPriceCents) == 1;
        if (changed) {
            jdbc.update("UPDATE product SET version = version + 1, updated_at = now() WHERE id = ?", productId);
        }
        return changed;
    }

    @Override
    public void recordPriceChange(UUID businessId, UUID productId, String presentationName, long oldPriceCents, long newPriceCents, UUID actorId) {
        jdbc(businessId).update(
                "INSERT INTO product_price_change (product_id, presentation_name, old_price_cents, new_price_cents, actor_id) VALUES (?, ?, ?, ?, ?)",
                productId, presentationName, oldPriceCents, newPriceCents, actorId);
    }

    @Override
    public Optional<UUID> defaultLocation(UUID businessId, UUID branchId) {
        return jdbc(businessId)
                .queryForList("SELECT id FROM stock_location WHERE branch_id = ? AND is_default", UUID.class, branchId)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Lot> findLot(UUID businessId, UUID productId, String code) {
        return jdbc(businessId)
                .query(
                        "SELECT id, code, expires_on FROM stock_lot WHERE product_id = ? AND code = ?",
                        (row, index) -> new Lot(row.getObject("id", UUID.class), row.getString("code"), row.getObject("expires_on", LocalDate.class)),
                        productId,
                        code)
                .stream()
                .findFirst();
    }

    @Override
    public Lot insertLot(UUID businessId, UUID productId, String code, LocalDate expiresOn) {
        var id = jdbc(businessId).queryForObject(
                "INSERT INTO stock_lot (product_id, code, expires_on) VALUES (?, ?, ?) RETURNING id",
                UUID.class,
                productId,
                code,
                expiresOn == null ? null : Date.valueOf(expiresOn));
        return new Lot(id, code, expiresOn);
    }

    @Override
    public Balance lockBalance(UUID businessId, UUID productId, UUID variantId, UUID locationId, UUID lotId) {
        var jdbc = jdbc(businessId);
        jdbc.update(
                """
                INSERT INTO stock_balance (product_id, variant_id, location_id, lot_id) VALUES (?, ?, ?, ?::uuid)
                ON CONFLICT ON CONSTRAINT stock_balance_unique DO NOTHING
                """,
                productId,
                variantId,
                locationId,
                lotId);
        return jdbc.queryForObject(
                """
                SELECT id, lot_id, quantity, value_cents FROM stock_balance
                WHERE variant_id = ? AND location_id = ? AND lot_id IS NOT DISTINCT FROM ?::uuid
                FOR UPDATE
                """,
                (row, index) -> toBalance(row),
                variantId,
                locationId,
                lotId);
    }

    @Override
    public List<Balance> lockLotBalances(UUID businessId, UUID variantId, UUID locationId) {
        return jdbc(businessId).query(
                """
                SELECT b.id, b.lot_id, b.quantity, b.value_cents
                FROM stock_balance b JOIN stock_lot l ON l.id = b.lot_id
                WHERE b.variant_id = ? AND b.location_id = ? AND b.quantity > 0
                ORDER BY l.expires_on NULLS LAST, l.code
                FOR UPDATE OF b
                """,
                (row, index) -> toBalance(row),
                variantId,
                locationId);
    }

    private static Balance toBalance(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Balance(row.getObject("id", UUID.class), row.getObject("lot_id", UUID.class), row.getLong("quantity"), row.getLong("value_cents"));
    }

    @Override
    public void saveBalance(UUID businessId, UUID balanceId, long quantity, long valueCents) {
        jdbc(businessId).update("UPDATE stock_balance SET quantity = ?, value_cents = ?, updated_at = now() WHERE id = ?", quantity, valueCents, balanceId);
    }

    @Override
    public Optional<Serial> findSerial(UUID businessId, UUID productId, String serial) {
        return jdbc(businessId)
                .query(
                        "SELECT id, variant_id, location_id, status FROM stock_serial WHERE product_id = ? AND serial = ?",
                        (row, index) -> new Serial(
                                row.getObject("id", UUID.class),
                                row.getObject("variant_id", UUID.class),
                                row.getObject("location_id", UUID.class),
                                "IN_STOCK".equals(row.getString("status"))),
                        productId,
                        serial)
                .stream()
                .findFirst();
    }

    @Override
    public UUID insertSerial(UUID businessId, UUID productId, UUID variantId, UUID locationId, String serial) {
        return jdbc(businessId).queryForObject(
                "INSERT INTO stock_serial (product_id, variant_id, location_id, serial, status) VALUES (?, ?, ?, ?, 'IN_STOCK') RETURNING id",
                UUID.class,
                productId,
                variantId,
                locationId,
                serial);
    }

    @Override
    public void moveSerialIn(UUID businessId, UUID serialId, UUID variantId, UUID locationId) {
        jdbc(businessId).update("UPDATE stock_serial SET status = 'IN_STOCK', variant_id = ?, location_id = ? WHERE id = ?", variantId, locationId, serialId);
    }

    @Override
    public void moveSerialOut(UUID businessId, UUID serialId) {
        jdbc(businessId).update("UPDATE stock_serial SET status = 'OUT', location_id = NULL WHERE id = ?", serialId);
    }

    @Override
    public List<LotTaken> lotsTakenBy(UUID businessId, UUID operationId, UUID variantId, MovementType out, MovementType back) {
        return jdbc(businessId).query(
                """
                SELECT m.lot_id, sum(-m.quantity) - coalesce((SELECT sum(r.quantity) FROM stock_movement r
                                                           WHERE r.type = ? AND r.source_operation_id = ? AND r.variant_id = ? AND r.lot_id = m.lot_id), 0) AS quantity,
                       sum(-m.value_cents) AS value_cents
                FROM stock_movement m
                WHERE m.type = ? AND m.operation_id = ? AND m.variant_id = ? AND m.lot_id IS NOT NULL
                GROUP BY m.lot_id
                ORDER BY m.lot_id
                """,
                (row, index) -> new LotTaken(row.getObject("lot_id", UUID.class), row.getLong("quantity"), row.getLong("value_cents")),
                back.name(), operationId, variantId, out.name(), operationId, variantId);
    }

    @Override
    public List<Serial> serialsTakenBy(UUID businessId, UUID operationId, UUID variantId, MovementType out) {
        return jdbc(businessId).query(
                """
                SELECT s.id, s.variant_id, s.location_id, s.status = 'IN_STOCK' AS in_stock, s.serial
                FROM stock_movement m JOIN stock_serial s ON s.id = m.serial_id
                WHERE m.type = ? AND m.operation_id = ? AND m.variant_id = ? AND s.status = 'OUT'
                """,
                (row, index) -> new Serial(
                        row.getObject("id", UUID.class), row.getObject("variant_id", UUID.class), row.getObject("location_id", UUID.class),
                        row.getBoolean("in_stock")),
                out.name(), operationId, variantId);
    }

    @Override
    public void insertMovement(UUID businessId, Movement movement) {
        jdbc(businessId).update(
                """
                INSERT INTO stock_movement (operation_id, type, product_id, variant_id, location_id, lot_id, serial_id, quantity, value_cents,
                                            balance_after, note, actor_id, source_operation_id)
                VALUES (?, ?, ?, ?, ?, ?::uuid, ?::uuid, ?, ?, ?, ?, ?, ?::uuid)
                """,
                movement.operationId(),
                movement.type().name(),
                movement.productId(),
                movement.variantId(),
                movement.locationId(),
                movement.lotId(),
                movement.serialId(),
                movement.quantity(),
                movement.valueCents(),
                movement.balanceAfter(),
                movement.note(),
                movement.actorId(),
                movement.sourceOperationId());
    }

    @Override
    public long totalStock(UUID businessId, UUID productId) {
        var total = jdbc(businessId).queryForObject("SELECT coalesce(sum(quantity), 0) FROM stock_balance WHERE product_id = ?", Long.class, productId);
        return total == null ? 0 : total;
    }

    @Override
    public MovementPage movements(UUID businessId, UUID productId, BranchView branches, String cursor, int limit, boolean includeValue) {
        var values = new ArrayList<Object>();
        values.add(productId);
        var where = new StringBuilder("m.product_id = ?");
        if (!branches.all()) {
            if (branches.branchIds().isEmpty()) {
                return new MovementPage(List.of(), null);
            }
            where.append(" AND sl.branch_id IN (").append(String.join(", ", Collections.nCopies(branches.branchIds().size(), "?"))).append(")");
            values.addAll(branches.branchIds());
        }
        if (cursor != null && !cursor.isBlank()) {
            where.append(" AND m.id < ?");
            values.add(parseCursor(cursor));
        }
        values.add(limit + 1);
        var rows = jdbc(businessId).query(
                """
                SELECT m.id, m.operation_id, m.occurred_at, m.type, v.name AS variant_name, l.code AS lot_code, l.expires_on, s.serial,
                       m.quantity, m.balance_after, m.value_cents, m.note,
                       staff.first_names, staff.paternal_surname
                FROM stock_movement m
                JOIN product_variant v ON v.id = m.variant_id
                JOIN stock_location sl ON sl.id = m.location_id
                LEFT JOIN stock_lot l ON l.id = m.lot_id
                LEFT JOIN stock_serial s ON s.id = m.serial_id
                LEFT JOIN staff_member staff ON staff.person_id = m.actor_id
                WHERE %s
                ORDER BY m.id DESC
                LIMIT ?
                """.formatted(where),
                (row, index) -> new MovementView(
                        row.getObject("id", UUID.class),
                        row.getObject("operation_id", UUID.class),
                        row.getTimestamp("occurred_at").toInstant(),
                        MovementType.valueOf(row.getString("type")),
                        row.getString("variant_name"),
                        row.getString("lot_code"),
                        row.getObject("expires_on", LocalDate.class),
                        row.getString("serial"),
                        row.getLong("quantity"),
                        row.getLong("balance_after"),
                        includeValue ? row.getLong("value_cents") : null,
                        row.getString("note"),
                        row.getString("first_names") == null ? null : row.getString("first_names") + " " + row.getString("paternal_surname")),
                values.toArray());
        var hasMore = rows.size() > limit;
        var page = hasMore ? rows.subList(0, limit) : rows;
        return new MovementPage(List.copyOf(page), hasMore ? page.getLast().id().toString() : null);
    }

    private static UUID parseCursor(String cursor) {
        try {
            return UUID.fromString(cursor);
        } catch (IllegalArgumentException exception) {
            throw new DomainException(Kind.INVALID, "INVALID_CURSOR", "Vuelve a cargar la lista.");
        }
    }
}
