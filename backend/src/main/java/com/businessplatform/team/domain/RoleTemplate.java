package com.businessplatform.team.domain;

import static com.businessplatform.team.AccessScope.ALL;
import static com.businessplatform.team.AccessScope.BRANCH;
import static com.businessplatform.team.AccessScope.OWN;
import static com.businessplatform.team.LimitKey.CREDIT_CENTS;
import static com.businessplatform.team.LimitKey.DISCOUNT_PERCENT;
import static com.businessplatform.team.LimitKey.STOCK_ADJUST_UNITS;
import static com.businessplatform.team.LimitKey.VOID_CENTS;
import static com.businessplatform.team.Permission.BUSINESS_CONFIGURE;
import static com.businessplatform.team.Permission.CASH_OPERATE;
import static com.businessplatform.team.Permission.CASH_VIEW;
import static com.businessplatform.team.Permission.COMMISSION_MANAGE;
import static com.businessplatform.team.Permission.COMMISSION_VIEW;
import static com.businessplatform.team.Permission.COST_VIEW;
import static com.businessplatform.team.Permission.CREDIT_AUTHORIZE;
import static com.businessplatform.team.Permission.DATA_EXPORT;
import static com.businessplatform.team.Permission.DISCOUNT_APPLY;
import static com.businessplatform.team.Permission.KITCHEN_VIEW;
import static com.businessplatform.team.Permission.PRICES_WHOLESALE_MANAGE;
import static com.businessplatform.team.Permission.PRICE_CHANGE;
import static com.businessplatform.team.Permission.PRODUCT_MANAGE;
import static com.businessplatform.team.Permission.PURCHASE_REGISTER;
import static com.businessplatform.team.Permission.PURCHASE_VIEW;
import static com.businessplatform.team.Permission.QUOTES_CREATE;
import static com.businessplatform.team.Permission.STOCK_TRANSFER;
import static com.businessplatform.team.Permission.REPORT_VIEW;
import static com.businessplatform.team.Permission.SALES_MISC_ITEM;
import static com.businessplatform.team.Permission.SALES_SELL;
import static com.businessplatform.team.Permission.SALES_VOID;
import static com.businessplatform.team.Permission.STAFF_MANAGE;
import static com.businessplatform.team.Permission.STOCK_ADJUST;
import static com.businessplatform.team.Permission.TABLES_SERVE;

import com.businessplatform.team.AccessScope;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Starting roles of every business. Each business can adjust them, except the owner. */
public enum RoleTemplate {
    OWNER("Dueño", allPermissions(), Map.of()),
    ADMINISTRATOR(
            "Administrador",
            Map.ofEntries(
                    Map.entry(SALES_SELL, ALL), Map.entry(DISCOUNT_APPLY, ALL), Map.entry(SALES_MISC_ITEM, ALL), Map.entry(SALES_VOID, ALL),
                    Map.entry(CASH_OPERATE, ALL), Map.entry(CASH_VIEW, ALL), Map.entry(COST_VIEW, ALL),
                    Map.entry(PRODUCT_MANAGE, ALL), Map.entry(PRICE_CHANGE, ALL), Map.entry(STOCK_ADJUST, ALL), Map.entry(PURCHASE_REGISTER, ALL),
                    Map.entry(PURCHASE_VIEW, ALL), Map.entry(CREDIT_AUTHORIZE, ALL), Map.entry(REPORT_VIEW, ALL),
                    Map.entry(STAFF_MANAGE, ALL), Map.entry(BUSINESS_CONFIGURE, ALL), Map.entry(COMMISSION_VIEW, ALL), Map.entry(COMMISSION_MANAGE, ALL),
                    Map.entry(PRICES_WHOLESALE_MANAGE, ALL), Map.entry(QUOTES_CREATE, ALL), Map.entry(STOCK_TRANSFER, ALL),
                    Map.entry(TABLES_SERVE, ALL), Map.entry(KITCHEN_VIEW, ALL)),
            Map.of(DISCOUNT_PERCENT, 20L, VOID_CENTS, 50_000L, CREDIT_CENTS, 100_000L, STOCK_ADJUST_UNITS, 100_000L)),
    MANAGER(
            "Encargado",
            Map.ofEntries(
                    Map.entry(SALES_SELL, BRANCH), Map.entry(DISCOUNT_APPLY, BRANCH), Map.entry(SALES_MISC_ITEM, BRANCH), Map.entry(SALES_VOID, BRANCH),
                    Map.entry(CASH_OPERATE, BRANCH), Map.entry(CASH_VIEW, BRANCH), Map.entry(PRODUCT_MANAGE, BRANCH),
                    Map.entry(STOCK_ADJUST, BRANCH), Map.entry(PURCHASE_REGISTER, BRANCH), Map.entry(PURCHASE_VIEW, BRANCH),
                    Map.entry(CREDIT_AUTHORIZE, BRANCH), Map.entry(REPORT_VIEW, BRANCH), Map.entry(COMMISSION_VIEW, BRANCH), Map.entry(QUOTES_CREATE, BRANCH),
                    Map.entry(STOCK_TRANSFER, BRANCH), Map.entry(TABLES_SERVE, BRANCH), Map.entry(KITCHEN_VIEW, BRANCH)),
            Map.of(DISCOUNT_PERCENT, 15L, VOID_CENTS, 10_000L, CREDIT_CENTS, 20_000L, STOCK_ADJUST_UNITS, 10_000L)),
    CASHIER(
            "Cajero",
            Map.of(SALES_SELL, BRANCH, DISCOUNT_APPLY, BRANCH, CASH_OPERATE, OWN, CREDIT_AUTHORIZE, BRANCH, REPORT_VIEW, OWN, QUOTES_CREATE, BRANCH,
                    TABLES_SERVE, BRANCH),
            Map.of(DISCOUNT_PERCENT, 5L, CREDIT_CENTS, 5_000L)),
    WAREHOUSE(
            "Almacén",
            Map.of(PRODUCT_MANAGE, BRANCH, STOCK_ADJUST, BRANCH, PURCHASE_REGISTER, BRANCH, PURCHASE_VIEW, BRANCH, COST_VIEW, BRANCH, REPORT_VIEW, BRANCH),
            Map.of(STOCK_ADJUST_UNITS, 5_000L)),
    SERVICE_PROFESSIONAL(
            "Profesional de servicio",
            Map.of(SALES_SELL, OWN, DISCOUNT_APPLY, OWN, REPORT_VIEW, OWN),
            Map.of(DISCOUNT_PERCENT, 5L)),
    ACCOUNTANT(
            "Contador",
            Map.of(CASH_VIEW, ALL, COST_VIEW, ALL, PURCHASE_VIEW, ALL, REPORT_VIEW, ALL, DATA_EXPORT, ALL, COMMISSION_VIEW, ALL),
            Map.of()),
    READ_ONLY("Solo lectura", Map.of(REPORT_VIEW, ALL), Map.of()),
    /** Takes orders at the tables; whether a waiter also charges is the owner's choice in the team screen. */
    WAITER("Mozo", Map.of(TABLES_SERVE, BRANCH, REPORT_VIEW, OWN), Map.of()),
    KITCHEN("Cocina", Map.of(KITCHEN_VIEW, BRANCH), Map.of());

    private final String displayName;
    private final Map<Permission, AccessScope> permissions;
    private final Map<LimitKey, Long> limits;

    RoleTemplate(String displayName, Map<Permission, AccessScope> permissions, Map<LimitKey, Long> limits) {
        this.displayName = displayName;
        this.permissions = permissions;
        this.limits = limits;
    }

    public String displayName() {
        return displayName;
    }

    public Map<Permission, AccessScope> permissions() {
        return permissions;
    }

    public Map<LimitKey, Long> limits() {
        return limits;
    }

    private static Map<Permission, AccessScope> allPermissions() {
        return Arrays.stream(Permission.values())
                .collect(Collectors.toMap(Function.identity(), permission -> ALL, (first, second) -> first, () -> new EnumMap<>(Permission.class)));
    }
}
