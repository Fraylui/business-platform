package com.businessplatform.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The vocabulary of products and stock. Quantities are thousandths of the base unit and money is
 * in cents, so fractions such as a quarter kilo never accumulate rounding errors.
 */
public final class InventoryModels {

    public static final long ONE_UNIT = 1_000;

    private InventoryModels() {}

    public enum ProductKind {
        PRODUCT,
        SERVICE
    }

    public enum StockUnit {
        UNIT,
        KILOGRAM,
        LITER,
        METER
    }

    public enum Tracking {
        NONE,
        LOT,
        SERIAL
    }

    public enum SerialKind {
        GENERIC,
        IMEI
    }

    public enum ProductStatus {
        ACTIVE,
        ARCHIVED
    }

    /** Orders the shelf the way the owner asks: by name, price or how much is left. */
    public enum ProductSort {
        NAME,
        PRICE_HIGH,
        PRICE_LOW,
        STOCK_LOW,
        STOCK_HIGH
    }

    public enum Attention {
        ALL,
        LOW_STOCK,
        EXPIRING
    }

    /** What a person can ask for. A physical count becomes a gain or a loss in the ledger. */
    public enum StockAction {
        OPENING(true),
        PURCHASE(true),
        ADJUSTMENT_IN(true),
        ADJUSTMENT_OUT(false),
        LOSS(false),
        EXPIRED(false),
        INTERNAL_USE(false),
        COUNT(true);

        private final boolean entry;

        StockAction(boolean entry) {
            this.entry = entry;
        }

        public boolean entry() {
            return entry;
        }

        public boolean needsNote() {
            return this == ADJUSTMENT_IN || this == ADJUSTMENT_OUT;
        }
    }

    public enum MovementType {
        OPENING,
        PURCHASE,
        ADJUSTMENT_IN,
        ADJUSTMENT_OUT,
        LOSS,
        EXPIRED,
        INTERNAL_USE,
        COUNT_GAIN,
        COUNT_LOSS,
        SALE,
        RETURN,
        LAYAWAY,
        LAYAWAY_RELEASE,
        /** Leaves a branch on its way to another. */
        TRANSFER_OUT,
        /** Arrives at the destination, or goes back to the origin when a transfer is cancelled. */
        TRANSFER_IN,
        /** What was sent and did not arrive. */
        TRANSFER_LOSS
    }

    /** A variant has a free name, or one value per axis of its product (its size and its color), from which its name is made. */
    public record VariantDraft(UUID id, String name, String barcode, List<String> values) {}

    public record PresentationDraft(UUID id, String name, long factor, long priceCents, String barcode) {}

    public record ProductDraft(
            ProductKind kind,
            String name,
            String brand,
            String lineName,
            StockUnit unit,
            Tracking tracking,
            SerialKind serialKind,
            long minimumStock,
            Integer warrantyMonths,
            String compatibility,
            boolean requiresPrescription,
            boolean controlled,
            List<VariantDraft> variants,
            List<PresentationDraft> presentations,
            List<String> variantAxes) {}

    public record ProductQuery(String search, ProductStatus status, Attention attention, ProductSort sort, String cursor, int limit) {}

    public record ProductSummary(
            UUID id,
            ProductKind kind,
            String name,
            String brand,
            String lineName,
            StockUnit unit,
            Tracking tracking,
            ProductStatus status,
            String presentationName,
            long priceCents,
            long stock,
            long minimumStock,
            boolean lowStock,
            LocalDate nearestExpiry,
            boolean expiringSoon,
            Long stockValueCents) {}

    public record ProductPage(List<ProductSummary> items, String nextCursor) {}

    public record VariantView(UUID id, String name, String barcode, long stock, List<String> values) {}

    public record PresentationView(UUID id, String name, long factor, long priceCents, String barcode) {}

    public record LotView(UUID id, String code, LocalDate expiresOn, long quantity) {}

    public record SerialView(UUID id, UUID variantId, String serial) {}

    public record ProductDetail(
            UUID id,
            int version,
            ProductKind kind,
            String name,
            String brand,
            String lineName,
            StockUnit unit,
            Tracking tracking,
            SerialKind serialKind,
            ProductStatus status,
            long minimumStock,
            Integer warrantyMonths,
            String compatibility,
            boolean requiresPrescription,
            boolean controlled,
            boolean hasMovements,
            long stock,
            Long stockValueCents,
            List<VariantView> variants,
            List<PresentationView> presentations,
            List<LotView> lots,
            List<SerialView> serials,
            List<String> variantAxes,
            /** Sent and not yet received, to or from the branches shown; never part of {@code stock}. */
            long inTransit) {}

    public record InventorySummary(long products, long lowStock, long expiring, int expiryAlertDays, Long stockValueCents) {}

    public record StockRequest(
            UUID productId,
            UUID variantId,
            UUID branchId,
            StockAction action,
            long quantity,
            Long totalCostCents,
            String lotCode,
            LocalDate expiresOn,
            List<String> serials,
            String note) {}

    public record StockResult(UUID operationId, UUID productId, int movements, long stock) {}

    public record MovementView(
            UUID id,
            UUID operationId,
            Instant occurredAt,
            MovementType type,
            String variantName,
            String lotCode,
            LocalDate expiresOn,
            String serial,
            long quantity,
            long balanceAfter,
            Long valueCents,
            String note,
            String actorName) {}

    public record MovementPage(List<MovementView> items, String nextCursor) {}
}
