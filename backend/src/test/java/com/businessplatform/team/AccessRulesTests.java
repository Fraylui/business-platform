package com.businessplatform.team;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.team.domain.RoleTemplate;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccessRulesTests {

    private static final UUID PERSON = UUID.randomUUID();
    private static final UUID HOME_BRANCH = UUID.randomUUID();
    private static final UUID OTHER_BRANCH = UUID.randomUUID();

    private static AccessContext worker(Map<Permission, AccessScope> permissions, Map<LimitKey, Long> limits) {
        return new AccessContext(PERSON, null, false, permissions, limits, Set.of(HOME_BRANCH), false);
    }

    @Test
    void managerTransfersInOwnBranchOnly() {
        var manager = worker(RoleTemplate.MANAGER.permissions(), Map.of());
        var cashier = worker(RoleTemplate.CASHIER.permissions(), Map.of());

        assertThat(manager.allows(Permission.STOCK_TRANSFER, HOME_BRANCH, UUID.randomUUID())).isTrue();
        assertThat(manager.allows(Permission.STOCK_TRANSFER, OTHER_BRANCH, UUID.randomUUID())).isFalse();
        assertThat(cashier.allows(Permission.STOCK_TRANSFER, HOME_BRANCH, PERSON)).isFalse();
        assertThat(RoleTemplate.ADMINISTRATOR.permissions()).containsEntry(Permission.STOCK_TRANSFER, AccessScope.ALL);
    }

    @Test
    void branchScopeStopsAtAssignedBranches() {
        var context = worker(Map.of(Permission.SALES_SELL, AccessScope.BRANCH), Map.of());

        assertThat(context.allows(Permission.SALES_SELL, HOME_BRANCH, UUID.randomUUID())).isTrue();
        assertThat(context.allows(Permission.SALES_SELL, OTHER_BRANCH, UUID.randomUUID())).isFalse();
    }

    @Test
    void ownScopeOnlyReachesThePersonsRecords() {
        var context = worker(Map.of(Permission.REPORT_VIEW, AccessScope.OWN), Map.of());

        assertThat(context.allows(Permission.REPORT_VIEW, HOME_BRANCH, PERSON)).isTrue();
        assertThat(context.allows(Permission.REPORT_VIEW, HOME_BRANCH, UUID.randomUUID())).isFalse();
        assertThat(context.allows(Permission.REPORT_VIEW, OTHER_BRANCH, PERSON)).isFalse();
    }

    @Test
    void missingPermissionsAreDenied() {
        var context = worker(Map.of(), Map.of());

        assertThat(context.has(Permission.SALES_VOID)).isFalse();
        assertThat(context.allows(Permission.SALES_VOID, HOME_BRANCH, PERSON)).isFalse();
    }

    @Test
    void limitsDenyWhatTheyDoNotCover() {
        var context = worker(Map.of(), Map.of(LimitKey.DISCOUNT_PERCENT, 5L));

        assertThat(context.withinLimit(LimitKey.DISCOUNT_PERCENT, 5)).isTrue();
        assertThat(context.withinLimit(LimitKey.DISCOUNT_PERCENT, 6)).isFalse();
        assertThat(context.withinLimit(LimitKey.VOID_CENTS, 1)).isFalse();
    }

    @Test
    void ownersHaveNoLimits() {
        var owner = new AccessContext(PERSON, null, true, Map.of(), Map.of(), Set.of(), true);

        assertThat(owner.withinLimit(LimitKey.VOID_CENTS, Long.MAX_VALUE)).isTrue();
    }

    @Test
    void onlyTheOwnerTemplateManagesTheSubscription() {
        assertThat(RoleTemplate.OWNER.permissions()).containsOnlyKeys(Permission.values());
        Arrays.stream(RoleTemplate.values())
                .filter(template -> template != RoleTemplate.OWNER)
                .forEach(template -> assertThat(template.permissions()).doesNotContainKey(Permission.SUBSCRIPTION_MANAGE));
    }

    @Test
    void startingRolesMatchTheAgreedResponsibilities() {
        assertThat(RoleTemplate.CASHIER.permissions()).doesNotContainKeys(Permission.SALES_VOID, Permission.COST_VIEW, Permission.PRICE_CHANGE);
        assertThat(RoleTemplate.WAREHOUSE.permissions()).doesNotContainKey(Permission.SALES_SELL);
        assertThat(RoleTemplate.ACCOUNTANT.permissions()).doesNotContainKeys(Permission.SALES_SELL, Permission.CASH_OPERATE);
        assertThat(RoleTemplate.READ_ONLY.permissions()).containsOnlyKeys(Permission.REPORT_VIEW);
        assertThat(RoleTemplate.WAITER.permissions()).containsOnlyKeys(Permission.TABLES_SERVE, Permission.REPORT_VIEW);
        assertThat(RoleTemplate.KITCHEN.permissions()).containsOnlyKeys(Permission.KITCHEN_VIEW);
        assertThat(RoleTemplate.CASHIER.permissions()).containsKey(Permission.TABLES_SERVE).doesNotContainKey(Permission.KITCHEN_VIEW);
    }
}
