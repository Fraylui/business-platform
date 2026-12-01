package com.businessplatform.team;

/** Every action a role can be allowed to perform. Code checks these, never role names. */
public enum Permission {
    SALES_SELL,
    DISCOUNT_APPLY,
    SALES_MISC_ITEM,
    SALES_VOID,
    CASH_OPERATE,
    CASH_VIEW,
    COST_VIEW,
    PRODUCT_MANAGE,
    PRICE_CHANGE,
    STOCK_ADJUST,
    PURCHASE_REGISTER,
    PURCHASE_VIEW,
    CREDIT_AUTHORIZE,
    REPORT_VIEW,
    COMMISSION_VIEW,
    COMMISSION_MANAGE,
    STAFF_MANAGE,
    BUSINESS_CONFIGURE,
    DATA_EXPORT,
    SUBSCRIPTION_MANAGE,
    /** Setting prices by quantity and the kinds of customer with their prices. */
    PRICES_WHOLESALE_MANAGE,
    /** Making and voiding quotes. */
    QUOTES_CREATE,
    /** Sending goods from a branch and receiving them in another. */
    STOCK_TRANSFER,
    /** Opening orders at a table or to take away and adding rounds to them. */
    TABLES_SERVE,
    /** Seeing what the kitchen has to prepare and marking it ready. */
    KITCHEN_VIEW
}
