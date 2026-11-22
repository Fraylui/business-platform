package com.businessplatform.automation.application;

import com.businessplatform.automation.application.port.RuleStore;
import com.businessplatform.automation.domain.RuleModels.NoticeView;
import com.businessplatform.automation.domain.RuleModels.RuleDraft;
import com.businessplatform.automation.domain.RuleModels.RuleView;
import com.businessplatform.automation.domain.RuleModels.RunView;
import com.businessplatform.automation.domain.RuleRules;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The owner's rules: who may change them, how many there can be, and what they did. */
@Service
public class RuleUseCases {

    private static final int HISTORY = 50;

    private final RuleStore store;

    public RuleUseCases(RuleStore store) {
        this.store = store;
    }

    public List<RuleView> rules(AccessContext context) {
        requireConfigure(context);
        return store.rules(context.businessId());
    }

    public RuleView create(AccessContext context, RuleDraft draft) {
        requireConfigure(context);
        var clean = RuleRules.validated(draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (store.count(businessId) >= RuleRules.MAX_RULES) {
                throw new DomainException(Kind.CONFLICT, "TOO_MANY_RULES", "Ya tienes %d reglas. Borra una que no uses.".formatted(RuleRules.MAX_RULES));
            }
            var id = store.insert(businessId, clean, context.personId());
            return store.find(businessId, id).orElseThrow(DomainException::notFound);
        });
    }

    public RuleView update(AccessContext context, UUID ruleId, int version, RuleDraft draft) {
        requireConfigure(context);
        var clean = RuleRules.validated(draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            store.find(businessId, ruleId).orElseThrow(DomainException::notFound);
            if (!store.update(businessId, ruleId, version, clean)) {
                throw new DomainException(Kind.CONFLICT, "RULE_CHANGED", "Alguien más cambió esta regla. Ábrela de nuevo.");
            }
            return store.find(businessId, ruleId).orElseThrow(DomainException::notFound);
        });
    }

    public void delete(AccessContext context, UUID ruleId) {
        requireConfigure(context);
        if (!store.delete(context.businessId(), ruleId)) {
            throw DomainException.notFound();
        }
    }

    public List<RunView> runs(AccessContext context) {
        requireConfigure(context);
        return store.runs(context.businessId(), HISTORY);
    }

    /** What the rules said. The owner and whoever configures the business read them. */
    public List<NoticeView> notices(AccessContext context) {
        requireConfigure(context);
        return store.notices(context.businessId(), HISTORY);
    }

    private static void requireConfigure(AccessContext context) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
    }
}
