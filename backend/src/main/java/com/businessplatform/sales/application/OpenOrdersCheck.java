package com.businessplatform.sales.application;

import com.businessplatform.cash.OpenOrders;
import com.businessplatform.sales.application.port.FoodStore;
import com.businessplatform.sales.application.port.TableOrderStore;
import com.businessplatform.sales.domain.FoodModels.OpenOrdersAtClose;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Tells the cash module whether a register may close. It reads only settings and orders, so it does not depend on
 * selling, which itself depends on the cash module.
 */
@Component
class OpenOrdersCheck implements OpenOrders {

    private final FoodStore food;
    private final TableOrderStore orders;

    OpenOrdersCheck(FoodStore food, TableOrderStore orders) {
        this.food = food;
        this.orders = orders;
    }

    @Override
    public boolean blockClosing(UUID businessId, UUID branchId) {
        return food.usesFood(businessId) && food.settings(businessId).openOrdersAtClose() == OpenOrdersAtClose.BLOCK
                && orders.openOrdersCount(businessId, branchId) > 0;
    }
}
