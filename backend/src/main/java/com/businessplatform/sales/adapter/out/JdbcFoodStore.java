package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.FoodStore;
import com.businessplatform.sales.domain.FoodModels.FoodSettings;
import com.businessplatform.sales.domain.FoodModels.OpenOrdersAtClose;
import com.businessplatform.sales.domain.FoodModels.StockMoment;
import com.businessplatform.sales.domain.FoodModels.TakeawayName;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcFoodStore implements FoodStore {

    private final TenancyService tenancy;

    JdbcFoodStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public boolean usesFood(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM business_capability
                               WHERE capability IN ('TABLE_SERVICE', 'TAKEAWAY_ORDERS', 'KITCHEN_SCREEN', 'KITCHEN_TICKET', 'RECIPES'))
                """,
                Boolean.class));
    }

    @Override
    public FoodSettings settings(UUID businessId) {
        return jdbc(businessId).queryForObject(
                "SELECT stock_moment, split_bill, open_orders_at_close, takeaway_name FROM food_setting",
                (row, index) -> new FoodSettings(
                        StockMoment.valueOf(row.getString("stock_moment")), row.getBoolean("split_bill"),
                        OpenOrdersAtClose.valueOf(row.getString("open_orders_at_close")), TakeawayName.valueOf(row.getString("takeaway_name"))));
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public boolean productExists(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM product WHERE id = ? AND status = 'ACTIVE')", Boolean.class, productId));
    }

    @Override
    public void markSoldOut(UUID businessId, UUID branchId, UUID productId, LocalDate day, UUID actorId) {
        jdbc(businessId).update("INSERT INTO sold_out_today (branch_id, product_id, day, marked_by) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
                branchId, productId, Date.valueOf(day), actorId);
    }

    @Override
    public void clearSoldOut(UUID businessId, UUID branchId, UUID productId, LocalDate day) {
        jdbc(businessId).update("DELETE FROM sold_out_today WHERE branch_id = ? AND product_id = ? AND day = ?", branchId, productId, Date.valueOf(day));
    }

    @Override
    public List<UUID> soldOut(UUID businessId, UUID branchId, LocalDate day) {
        return jdbc(businessId).queryForList("SELECT product_id FROM sold_out_today WHERE branch_id = ? AND day = ? ORDER BY marked_at",
                UUID.class, branchId, Date.valueOf(day));
    }

    @Override
    public boolean isSoldOut(UUID businessId, UUID branchId, UUID productId, LocalDate day) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM sold_out_today WHERE branch_id = ? AND product_id = ? AND day = ?)", Boolean.class,
                branchId, productId, Date.valueOf(day)));
    }

    @Override
    public void saveSettings(UUID businessId, FoodSettings settings) {
        jdbc(businessId).update(
                "UPDATE food_setting SET stock_moment = ?, split_bill = ?, open_orders_at_close = ?, takeaway_name = ?",
                settings.stockMoment().name(), settings.splitBill(), settings.openOrdersAtClose().name(), settings.takeawayName().name());
    }
}
