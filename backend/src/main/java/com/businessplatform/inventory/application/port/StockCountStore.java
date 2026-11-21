package com.businessplatform.inventory.application.port;

import com.businessplatform.inventory.domain.StockCountModels.CountPending;
import com.businessplatform.inventory.domain.StockCountModels.CountStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Where guided counts and their lines are kept. */
public interface StockCountStore {

    record Header(UUID id, UUID branchId, String name, CountStatus status, Instant startedAt, String startedBy) {}

    /** A product variant that can be counted: an active product whose stock is not split into lots or serials. */
    record Countable(UUID productId, List<UUID> variantIds) {}

    record Row(UUID productId, UUID variantId, String name, String unit, long counted, long expected, long stockNow, long valueNow, String countedBy, Instant countedAt) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean branchExists(UUID businessId, UUID branchId);

    /** Starts a count, or answers empty when the branch already has one open. */
    Optional<UUID> start(UUID businessId, UUID branchId, String name, UUID personId);

    Optional<Header> open(UUID businessId, UUID branchId);

    Optional<Header> find(UUID businessId, UUID countId);

    /** Locks the count until the transaction ends, so a confirmation and a cancellation never both happen. */
    Optional<Header> lock(UUID businessId, UUID countId);

    Optional<Countable> countable(UUID businessId, UUID productId);

    /** Stock at the branch's main location, the one a count adjusts. */
    long stockOf(UUID businessId, UUID variantId, UUID branchId);

    void saveLine(UUID businessId, UUID countId, UUID productId, UUID variantId, long counted, long expected, UUID personId);

    List<Row> lines(UUID businessId, UUID countId, UUID branchId);

    /** What is left to count; every word given must appear in the product's search text. */
    List<CountPending> pending(UUID businessId, UUID countId, List<String> words, int limit);

    long pendingTotal(UUID businessId, UUID countId);

    void close(UUID businessId, UUID countId, CountStatus status, UUID personId, UUID operationId);
}
