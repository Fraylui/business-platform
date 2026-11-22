package com.businessplatform.apikey;

/** What a key may read. The first version only reads: no scope writes or deletes anything. */
public enum ApiScope {
    /** Products, prices and stock, never costs. */
    PRODUCTS_READ,
    /** Branches and each day's sales. */
    SALES_READ
}
