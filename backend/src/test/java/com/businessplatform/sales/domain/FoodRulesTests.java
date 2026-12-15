package com.businessplatform.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.sales.domain.ComboModels.ComboGroup;
import com.businessplatform.sales.domain.ComboModels.ComboGroupRequest;
import com.businessplatform.sales.domain.ComboModels.ComboOption;
import com.businessplatform.sales.domain.DiningTableModels.TableLayoutEntry;
import com.businessplatform.sales.domain.FoodModels.TakeawayName;
import com.businessplatform.sales.domain.TableOrderModels.RoundLineRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class FoodRulesTests {

    private static final UUID SOUP = UUID.randomUUID();
    private static final UUID SALAD = UUID.randomUUID();
    private static final UUID CHICKEN = UUID.randomUUID();
    private static final UUID MENU = UUID.randomUUID();

    private static void fails(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(DomainException.class, error -> assertThat(error.code()).isEqualTo(code));
    }

    private static ComboGroupRequest group(String name, Boolean required, UUID... options) {
        return new ComboGroupRequest(name, required, options == null ? null : Arrays.asList(options));
    }

    @Test
    void aMenuNeedsNamedDistinctGroupsWithValidOptions() {
        fails(() -> ComboRules.check(MENU, null), "COMBO_REQUIRED");
        fails(() -> ComboRules.check(MENU, Collections.nCopies(7, group("Entrada", true, SOUP))), "TOO_MANY_GROUPS");
        fails(() -> ComboRules.check(MENU, Collections.singletonList(null)), "GROUP_NAME_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group(null, true, SOUP))), "GROUP_NAME_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("   ", true, SOUP))), "GROUP_NAME_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("x".repeat(41), true, SOUP))), "GROUP_NAME_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("Entrada", true, SOUP), group("ENTRADA ", true, SALAD))), "GROUP_NAME_REPEATED");
        fails(() -> ComboRules.check(MENU, List.of(new ComboGroupRequest("Entrada", true, null))), "GROUP_OPTIONS_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("Entrada", true))), "GROUP_OPTIONS_INVALID");
        var thirteen = IntStream.range(0, 13).mapToObj(i -> UUID.randomUUID()).toArray(UUID[]::new);
        fails(() -> ComboRules.check(MENU, List.of(group("Entrada", true, thirteen))), "GROUP_OPTIONS_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("Entrada", true, SOUP, null))), "GROUP_OPTIONS_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("Entrada", true, SOUP, MENU))), "GROUP_OPTIONS_INVALID");
        fails(() -> ComboRules.check(MENU, List.of(group("Entrada", true, SOUP, SOUP))), "GROUP_OPTIONS_INVALID");
    }

    @Test
    void groupsAreTrimmedAndRequiredUnlessSaidOtherwise() {
        var clean = ComboRules.check(MENU, List.of(group("  Entrada ", null, SOUP, SALAD), group("Postre", false, CHICKEN)));

        assertThat(clean).containsExactly(
                new ComboGroupRequest("Entrada", true, List.of(SOUP, SALAD)), new ComboGroupRequest("Postre", false, List.of(CHICKEN)));
        assertThat(ComboRules.check(MENU, List.of())).isEmpty();
    }

    @Test
    void theCustomerPicksOneOptionPerGroupAndEveryRequiredOne() {
        var groups = List.of(
                new ComboGroup(UUID.randomUUID(), "Entrada", true, List.of(new ComboOption(SOUP, "Sopa"), new ComboOption(SALAD, "Ensalada"))),
                new ComboGroup(UUID.randomUUID(), "Extra", false, List.of(new ComboOption(CHICKEN, "Presa"))));

        assertThat(ComboRules.choices("Menú", groups, List.of(SALAD))).containsExactly(SALAD);
        assertThat(ComboRules.choices("Menú", groups, List.of(CHICKEN, SOUP))).containsExactly(SOUP, CHICKEN);
        fails(() -> ComboRules.choices("Menú", groups, null), "COMBO_CHOICE_MISSING");
        fails(() -> ComboRules.choices("Menú", groups, List.of(SOUP, SALAD)), "ONE_CHOICE_PER_GROUP");
        fails(() -> ComboRules.choices("Menú", groups, List.of(SOUP, MENU)), "CHOICE_NOT_IN_COMBO");
    }

    @Test
    void aRoundBringsValidDishesAndKeepsTheOrderShort() {
        var dish = new RoundLineRequest(SOUP, null, null, 1000, null, List.of());

        TableOrderRules.checkRound(List.of(dish), 149);
        fails(() -> TableOrderRules.checkRound(null, 0), "ROUND_EMPTY");
        fails(() -> TableOrderRules.checkRound(List.of(), 0), "ROUND_EMPTY");
        fails(() -> TableOrderRules.checkRound(List.of(dish), 150), "ORDER_TOO_LONG");
        fails(() -> TableOrderRules.checkRound(Collections.singletonList(null), 0), "PRODUCT_REQUIRED");
        fails(() -> TableOrderRules.checkRound(List.of(new RoundLineRequest(null, null, null, 1000, null, null)), 0), "PRODUCT_REQUIRED");
        fails(() -> TableOrderRules.checkRound(List.of(new RoundLineRequest(SOUP, null, null, 0, null, null)), 0), "QUANTITY_INVALID");
        fails(() -> TableOrderRules.checkRound(List.of(new RoundLineRequest(SOUP, null, null, 1_000_000_001L, null, null)), 0), "QUANTITY_INVALID");
        assertThat(TableOrderRules.code(42)).isEqualTo("C-000042");
    }

    @Test
    void notesNamesAndReasonsAreTrimmedAndLimited() {
        assertThat(TableOrderRules.note(null)).isNull();
        assertThat(TableOrderRules.note("  ")).isNull();
        assertThat(TableOrderRules.note(" sin ají ")).isEqualTo("sin ají");
        fails(() -> TableOrderRules.note("x".repeat(121)), "NOTE_TOO_LONG");

        assertThat(TableOrderRules.customerName("Ana", TakeawayName.NEVER)).isNull();
        assertThat(TableOrderRules.customerName(null, TakeawayName.OPTIONAL)).isNull();
        assertThat(TableOrderRules.customerName(" Ana ", TakeawayName.ALWAYS)).isEqualTo("Ana");
        fails(() -> TableOrderRules.customerName(" ", TakeawayName.ALWAYS), "CUSTOMER_NAME_REQUIRED");
        fails(() -> TableOrderRules.customerName("x".repeat(61), TakeawayName.OPTIONAL), "NAME_TOO_LONG");

        assertThat(TableOrderRules.reason(" se enfrió ")).isEqualTo("se enfrió");
        fails(() -> TableOrderRules.reason(null), "REASON_REQUIRED");
        fails(() -> TableOrderRules.reason("x".repeat(121)), "REASON_TOO_LONG");
    }

    @Test
    void aBranchLayoutHasNamedDistinctTables() {
        var table = UUID.randomUUID();

        assertThat(DiningTableRules.defaultNames()).hasSize(6).startsWith("Mesa 1").endsWith("Mesa 6");
        assertThat(DiningTableRules.checkLayout(List.of(new TableLayoutEntry(table, " Terraza ")))).containsExactly(new TableLayoutEntry(table, "Terraza"));
        fails(() -> DiningTableRules.checkLayout(null), "TABLES_REQUIRED");
        var tooMany = new ArrayList<TableLayoutEntry>();
        IntStream.rangeClosed(1, 61).forEach(i -> tooMany.add(new TableLayoutEntry(null, "Mesa " + i)));
        fails(() -> DiningTableRules.checkLayout(tooMany), "TOO_MANY_TABLES");
        fails(() -> DiningTableRules.checkLayout(Collections.singletonList(null)), "TABLE_NAME_INVALID");
        fails(() -> DiningTableRules.checkLayout(List.of(new TableLayoutEntry(null, null))), "TABLE_NAME_INVALID");
        fails(() -> DiningTableRules.checkLayout(List.of(new TableLayoutEntry(null, "x".repeat(31)))), "TABLE_NAME_INVALID");
        fails(() -> DiningTableRules.checkLayout(List.of(new TableLayoutEntry(null, "Barra"), new TableLayoutEntry(null, "barra"))), "TABLE_NAME_TAKEN");
    }
}
