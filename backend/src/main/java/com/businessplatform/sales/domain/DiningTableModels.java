package com.businessplatform.sales.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DiningTableModels {

    private DiningTableModels() {}

    /** What the waiter sees on each table card: free, being served, or waiting to be charged. */
    public enum TableStatus {
        FREE,
        OPEN,
        TO_CHARGE
    }

    public record TableView(UUID id, String name, int position, TableStatus status, UUID orderId, Instant openedAt, String waiterName) {}

    /** One table as the business lays them out; without {@code id} it is a new table. */
    public record TableLayoutEntry(UUID id, String name) {}

    public record TableLayout(List<TableLayoutEntry> tables) {}
}
