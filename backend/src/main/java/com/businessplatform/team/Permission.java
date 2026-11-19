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
    SUBSCRIPTION_MANAGE
}
