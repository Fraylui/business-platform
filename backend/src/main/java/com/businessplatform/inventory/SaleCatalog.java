package com.businessplatform.inventory;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the counter needs to know to offer any product, whatever the business sells. */
public interface SaleCatalog {

    /** Never stocked means nobody registered it yet. Out of stock means it ran out. Blocked can never be sold yet. */
    enum Availability {
        AVAILABLE,
        BLOCKED,
        SERVICE,
        EXPIRED,
        OUT_OF_STOCK,
        NEVER_STOCKED
    }

    enum Unit {
        UNIT,
        KILOGRAM,
        LITER,
        METER
    }

    enum Tracking {
        NONE,
        LOT,
        SERIAL
    }

    record Presentation(UUID id, String name, long factor, long priceCents, String barcode) {}

    record Variant(UUID id, String name, String barcode, long available, List<String> serials, List<String> values) {}

    record Alternative(UUID id, String name, String brand, long available) {}

    record Item(
            UUID id,
            boolean service,
            String name,
            String brand,
            String lineName,
            Unit unit,
            Tracking tracking,
            boolean requiresPrescription,
            Integer warrantyMonths,
            String compatibility,
            Availability availability,
            long available,
            LocalDate nearestExpiry,
            List<Variant> variants,
            List<Presentation> presentations,
            List<Alternative> alternatives,
            List<String> variantAxes) {}

    record Query(UUID branchId, String text, String lineName, String brand, LocalDate today, int limit) {}

    List<Item> search(UUID businessId, Query query);

    /** Keeps the order of the given products. */
    List<Item> byIds(UUID businessId, UUID branchId, List<UUID> productIds, LocalDate today);
}
