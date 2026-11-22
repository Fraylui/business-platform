package com.businessplatform.inventory.application.port;

import com.businessplatform.inventory.SaleStock;
import com.businessplatform.inventory.domain.InventoryModels.MovementPage;
import com.businessplatform.inventory.domain.InventoryModels.MovementType;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.application.port.ProductStore.BranchView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface StockStore {

    record StockProduct(UUID id, ProductKind kind, Tracking tracking, SerialKind serialKind, ProductStatus status, List<UUID> variantIds) {}

    record Lot(UUID id, String code, LocalDate expiresOn) {}

    record Balance(UUID id, UUID lotId, long quantity, long valueCents) {}

    record Serial(UUID id, UUID variantId, UUID locationId, boolean inStock) {}

    record Movement(
            UUID operationId,
            MovementType type,
            UUID productId,
            UUID variantId,
            UUID locationId,
            UUID lotId,
            UUID serialId,
            long quantity,
            long valueCents,
            long balanceAfter,
            String note,
            UUID actorId,
            UUID sourceOperationId) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Serializes every stock change of one product, so its balance can never be raced. */
    Optional<StockProduct> lockProduct(UUID businessId, UUID productId);

    /** How much of the product the branch has, every variant together, next to the minimum the owner set. */
    record BranchLevel(long stock, long minimum) {}

    BranchLevel branchLevel(UUID businessId, UUID productId, UUID branchId);

    /** Locks the product and returns what a sale needs to know about it. */
    Optional<SaleStock.Sellable> lockSellable(UUID businessId, UUID productId);

    boolean hadPriceSince(UUID businessId, UUID productId, String presentationName, long priceCents, Instant since);

    /** Lots that can still be sold today, the ones that expire first at the top. */
    List<Balance> lockSellableLots(UUID businessId, UUID variantId, UUID locationId, LocalDate today);

    boolean hasExpiredStock(UUID businessId, UUID variantId, UUID locationId, LocalDate today);

    Optional<UUID> defaultLocation(UUID businessId, UUID branchId);

    /** A presentation of an active product, with its product's name. */
    record PresentationInfo(UUID id, String productName, String name, long factor, long priceCents) {}

    Optional<PresentationInfo> presentation(UUID businessId, UUID productId, UUID presentationId);

    /** False when the price is no longer the one the person saw. Bumps the product's version, so an open form notices. */
    boolean changePresentationPrice(UUID businessId, UUID productId, UUID presentationId, long seenPriceCents, long newPriceCents);

    void recordPriceChange(UUID businessId, UUID productId, String presentationName, long oldPriceCents, long newPriceCents, UUID actorId);

    Optional<Lot> findLot(UUID businessId, UUID productId, String code);

    Lot insertLot(UUID businessId, UUID productId, String code, LocalDate expiresOn);

    Balance lockBalance(UUID businessId, UUID productId, UUID variantId, UUID locationId, UUID lotId);

    /** Lots that still have stock, the ones that expire first at the top. */
    List<Balance> lockLotBalances(UUID businessId, UUID variantId, UUID locationId);

    void saveBalance(UUID businessId, UUID balanceId, long quantity, long valueCents);

    Optional<Serial> findSerial(UUID businessId, UUID productId, String serial);

    UUID insertSerial(UUID businessId, UUID productId, UUID variantId, UUID locationId, String serial);

    void moveSerialIn(UUID businessId, UUID serialId, UUID variantId, UUID locationId);

    void moveSerialOut(UUID businessId, UUID serialId);

    void insertMovement(UUID businessId, Movement movement);

    /** How much of each lot a sale took for a variant, minus what already came back to the shelf. */
    record LotTaken(UUID lotId, long quantity, long valueCents) {}

    List<LotTaken> lotsTakenBy(UUID businessId, UUID operationId, UUID variantId, MovementType out, MovementType back);

    /** The serials a sale took for a variant that are still out of stock. */
    List<Serial> serialsTakenBy(UUID businessId, UUID operationId, UUID variantId, MovementType out);

    long totalStock(UUID businessId, UUID productId);

    MovementPage movements(UUID businessId, UUID productId, BranchView branches, String cursor, int limit, boolean includeValue);
}
