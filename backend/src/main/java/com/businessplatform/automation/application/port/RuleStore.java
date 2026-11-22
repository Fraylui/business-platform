package com.businessplatform.automation.application.port;

import com.businessplatform.automation.domain.RuleModels.NoticeView;
import com.businessplatform.automation.domain.RuleModels.RuleDraft;
import com.businessplatform.automation.domain.RuleModels.RuleView;
import com.businessplatform.automation.domain.RuleModels.RunOutcome;
import com.businessplatform.automation.domain.RuleModels.RunView;
import com.businessplatform.automation.domain.RuleModels.Trigger;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface RuleStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    List<RuleView> rules(UUID businessId);

    Optional<RuleView> find(UUID businessId, UUID ruleId);

    int count(UUID businessId);

    UUID insert(UUID businessId, RuleDraft rule, UUID createdBy);

    /** Saves the change only if nobody changed the rule since this version; says whether it did. */
    boolean update(UUID businessId, UUID ruleId, int version, RuleDraft rule);

    boolean delete(UUID businessId, UUID ruleId);

    List<RuleView> enabledFor(UUID businessId, Trigger trigger);

    int notifiedSince(UUID businessId, UUID ruleId, Instant since);

    /** Records that the rule acted on this event, unless it already did; says whether this call recorded it. */
    boolean recordRun(UUID businessId, UUID ruleId, UUID eventId, RunOutcome outcome, String detail);

    void addNotice(UUID businessId, UUID ruleId, UUID eventId, String title, String body);

    List<RunView> runs(UUID businessId, int limit);

    List<NoticeView> notices(UUID businessId, int limit);
}
