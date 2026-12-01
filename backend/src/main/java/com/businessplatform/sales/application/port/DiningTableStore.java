package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.DiningTableModels.TableLayoutEntry;
import com.businessplatform.sales.domain.DiningTableModels.TableView;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public interface DiningTableStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean tableServiceEnabled(UUID businessId);

    boolean branchExists(UUID businessId, UUID branchId);

    /** True when the branch never had a table, not even a removed one. */
    boolean neverHadTables(UUID businessId, UUID branchId);

    /** The active tables of the branch in order, each with its open order if it has one. */
    List<TableView> tables(UUID businessId, UUID branchId);

    /** Locks the branch's tables so two layouts are not saved over each other. */
    void lockBranchTables(UUID businessId, UUID branchId);

    /** True when the table belongs to the branch and is active. */
    boolean activeTableOf(UUID businessId, UUID branchId, UUID tableId);

    /** True when the table has an order that is still open. */
    boolean hasOpenOrder(UUID businessId, UUID tableId);

    void deactivateAllBut(UUID businessId, UUID branchId, List<UUID> keep);

    void update(UUID businessId, UUID tableId, String name, int position);

    void insert(UUID businessId, UUID branchId, String name, int position);
}
