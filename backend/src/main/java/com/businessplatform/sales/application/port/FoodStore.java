package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.FoodModels.FoodSettings;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The food settings of one business. */
public interface FoodStore {

    /** True when the business uses any of the food abilities: tables, takeaway, kitchen or recipes. */
    boolean usesFood(UUID businessId);

    FoodSettings settings(UUID businessId);

    void saveSettings(UUID businessId, FoodSettings settings);

    boolean branchExists(UUID businessId, UUID branchId);

    boolean productExists(UUID businessId, UUID productId);

    void markSoldOut(UUID businessId, UUID branchId, UUID productId, LocalDate day, UUID actorId);

    void clearSoldOut(UUID businessId, UUID branchId, UUID productId, LocalDate day);

    List<UUID> soldOut(UUID businessId, UUID branchId, LocalDate day);

    boolean isSoldOut(UUID businessId, UUID branchId, UUID productId, LocalDate day);
}
