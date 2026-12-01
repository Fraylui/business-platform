package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.application.port.FoodStore;
import com.businessplatform.sales.domain.FoodModels.FoodSettings;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The rules each food business chooses for itself. Anyone in the business reads them; only who configures it changes them. */
@Service
public class FoodUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private final FoodStore store;
    private final Clock clock;

    public FoodUseCases(FoodStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** What the branch ran out of today. Anyone who sells or serves there sees it. */
    public List<UUID> soldOut(AccessContext context, UUID branchId) {
        requireSeller(context, branchId);
        return store.soldOut(context.businessId(), branchId, today());
    }

    /** Takes a dish off today's menu in the branch, or puts it back. Tomorrow it is back on its own. */
    public List<UUID> markSoldOut(AccessContext context, UUID branchId, UUID productId, boolean soldOut) {
        requireSeller(context, branchId);
        var businessId = context.businessId();
        if (!store.branchExists(businessId, branchId) || !store.productExists(businessId, productId)) {
            throw DomainException.notFound();
        }
        if (soldOut) {
            store.markSoldOut(businessId, branchId, productId, today(), context.personId());
        } else {
            store.clearSoldOut(businessId, branchId, productId, today());
        }
        return store.soldOut(businessId, branchId, today());
    }

    private static void requireSeller(AccessContext context, UUID branchId) {
        var person = context.personId();
        if (!context.allows(Permission.TABLES_SERVE, branchId, person) && !context.allows(Permission.SALES_SELL, branchId, person)) {
            throw DomainException.notFound();
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    public FoodSettings settings(AccessContext context) {
        requireFood(context);
        return store.settings(context.businessId());
    }

    public FoodSettings saveSettings(AccessContext context, FoodSettings settings) {
        requireFood(context);
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        if (settings == null || settings.stockMoment() == null || settings.openOrdersAtClose() == null || settings.takeawayName() == null) {
            throw new DomainException(Kind.INVALID, "FOOD_SETTINGS_INCOMPLETE", "Elige una opción en cada ajuste de comida.");
        }
        store.saveSettings(context.businessId(), settings);
        return settings;
    }

    void requireFood(AccessContext context) {
        if (!store.usesFood(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "FOOD_NOT_ENABLED", "Este negocio no tiene activadas las funciones de comida.");
        }
    }
}
