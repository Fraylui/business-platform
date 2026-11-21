package com.businessplatform.purchase.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only questions about what sells, what is left and who last sold it to the business. */
public interface ReorderStore {

    boolean branchExists(UUID businessId, UUID branchId);

    /**
     * One row per active product variant of the branch that has sold since {@code since} or has a minimum, with its last
     * purchase at that branch when there is one.
     */
    record Candidate(
            UUID productId,
            UUID variantId,
            String name,
            String unit,
            long stock,
            long minimum,
            long sold,
            UUID supplierId,
            String supplierName,
            String supplierPhone,
            String presentationName,
            long presentationFactor,
            Long unitCostCents) {}

    List<Candidate> candidates(UUID businessId, UUID branchId, Instant since);
}
