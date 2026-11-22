package com.businessplatform.inventory.application.port;

import com.businessplatform.inventory.domain.InventoryModels.InventorySummary;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductDetail;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductPage;
import com.businessplatform.inventory.domain.InventoryModels.ProductQuery;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import com.businessplatform.inventory.domain.InventoryModels.VariantDraft;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

public interface ProductStore {

    /** The branches a person can see. Empty means every branch of the business. */
    record BranchView(boolean all, Set<UUID> branchIds) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Which of these search texts already belong to an active product. */
    Set<String> activeSearchTexts(UUID businessId, Collection<String> searchTexts);

    /** Which of these barcodes already belong to any product. */
    Set<String> takenBarcodes(UUID businessId, Collection<String> barcodes);

    UUID insert(UUID businessId, ProductDraft draft);

    void update(UUID businessId, UUID productId, ProductDraft draft);

    void replaceVariants(UUID businessId, UUID productId, List<String> axes, List<VariantDraft> variants);

    void replacePresentations(UUID businessId, UUID productId, List<PresentationDraft> presentations);

    void recordPriceChange(UUID businessId, UUID productId, String presentationName, Long oldPriceCents, long newPriceCents, UUID actorId);

    Optional<ProductDetail> find(UUID businessId, UUID productId, BranchView branches);

    /** Holds the product until the transaction ends, so two people cannot overwrite each other. */
    boolean lock(UUID businessId, UUID productId);

    boolean variantHasHistory(UUID businessId, UUID variantId);

    void changeStatus(UUID businessId, UUID productId, ProductStatus status);

    ProductPage search(UUID businessId, ProductQuery query, BranchView branches, LocalDate expiringBy, boolean includeValue);

    InventorySummary summary(UUID businessId, BranchView branches, LocalDate today, boolean includeValue);

    List<String> lines(UUID businessId);

    int expiryAlertDays(UUID businessId);

    void changeExpiryAlertDays(UUID businessId, int days);

    void recordEvent(UUID businessId, UUID actorId, String action, UUID productId);

    /** The next number of the business's own label codes. */
    long nextInternalBarcodeNumber(UUID businessId);

    /** Gives the variant this code unless the code is already taken; says whether it was given. */
    boolean addVariantBarcodeIfFree(UUID businessId, String code, UUID productId, UUID variantId);

    /** Moves the product's version on, so a form opened before a change cannot overwrite it. */
    void touch(UUID businessId, UUID productId);
}
