package com.businessplatform.sales.domain;

/** How a food business works: each rule changes from one business to another, so each one is a setting. */
public final class FoodModels {

    private FoodModels() {}

    /** When the ingredients of a dish leave the stock. */
    public enum StockMoment {
        ON_CHARGE,
        ON_KITCHEN
    }

    /** What closing the cash register does while some orders are still open. */
    public enum OpenOrdersAtClose {
        WARN,
        BLOCK
    }

    /** Whether a takeaway order asks for the customer's name to call them. */
    public enum TakeawayName {
        NEVER,
        OPTIONAL,
        ALWAYS
    }

    public record FoodSettings(StockMoment stockMoment, boolean splitBill, OpenOrdersAtClose openOrdersAtClose, TakeawayName takeawayName) {}
}
