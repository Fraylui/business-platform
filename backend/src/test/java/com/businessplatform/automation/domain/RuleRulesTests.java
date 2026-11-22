package com.businessplatform.automation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.automation.domain.RuleModels.ActionKind;
import com.businessplatform.automation.domain.RuleModels.Condition;
import com.businessplatform.automation.domain.RuleModels.Fact;
import com.businessplatform.automation.domain.RuleModels.Operator;
import com.businessplatform.automation.domain.RuleModels.RuleDraft;
import com.businessplatform.automation.domain.RuleModels.Trigger;
import com.businessplatform.common.DomainException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleRulesTests {

    private static RuleDraft rule(Trigger trigger, Condition... conditions) {
        return new RuleDraft("Mi regla", trigger, List.of(conditions), ActionKind.NOTIFY, true);
    }

    @Test
    void aBigSaleMatchesAndASmallOneDoesNot() {
        var conditions = List.of(new Condition(Fact.TOTAL, Operator.GREATER_THAN, "50000"));
        assertThat(RuleRules.matches(conditions, Map.of("totalCents", 60000))).isTrue();
        assertThat(RuleRules.matches(conditions, Map.of("totalCents", 50000))).isFalse();
    }

    @Test
    void aCashDifferenceCountsBothWays() {
        var conditions = List.of(new Condition(Fact.DIFFERENCE, Operator.AT_LEAST_ABSOLUTE, "1000"));
        assertThat(RuleRules.matches(conditions, Map.of("differenceCents", -1500))).isTrue();
        assertThat(RuleRules.matches(conditions, Map.of("differenceCents", 1000))).isTrue();
        assertThat(RuleRules.matches(conditions, Map.of("differenceCents", 500))).isFalse();
    }

    @Test
    void choicesAndYesOrNoCompareAsText() {
        assertThat(RuleRules.matches(List.of(new Condition(Fact.METHOD, Operator.NOT_EQUALS, "CASH")), Map.of("method", "YAPE"))).isTrue();
        assertThat(RuleRules.matches(List.of(new Condition(Fact.OFFLINE, Operator.EQUALS, "true")), Map.of("offline", true))).isTrue();
    }

    @Test
    void aMissingFactNeverMatches() {
        assertThat(RuleRules.matches(List.of(new Condition(Fact.TOTAL, Operator.GREATER_THAN, "0")), Map.of())).isFalse();
    }

    @Test
    void refusesFactsTheTriggerDoesNotCarryAndFreeText() {
        assertThatThrownBy(() -> RuleRules.validated(rule(Trigger.CASH_CLOSED, new Condition(Fact.METHOD, Operator.EQUALS, "CASH"))))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> RuleRules.validated(rule(Trigger.SALE_COMPLETED, new Condition(Fact.TOTAL, Operator.GREATER_THAN, "mucho"))))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> RuleRules.validated(rule(Trigger.SALE_COMPLETED, new Condition(Fact.METHOD, Operator.GREATER_THAN, "CASH"))))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void readsAsOneSentence() {
        var rule = RuleRules.validated(rule(Trigger.CASH_CLOSED, new Condition(Fact.DIFFERENCE, Operator.AT_LEAST_ABSOLUTE, "1000")));
        assertThat(RuleRules.summary(rule)).isEqualTo("Cuando haya un cierre de caja y la diferencia de caja sea de S/ 10.00 o más, a favor o en contra, avísame.");
        assertThat(RuleRules.money(123456)).isEqualTo("S/ 1,234.56");
    }
}
