package com.businessplatform.automation.adapter.in;

import com.businessplatform.automation.application.RuleUseCases;
import com.businessplatform.automation.domain.RuleModels.ActionKind;
import com.businessplatform.automation.domain.RuleModels.Condition;
import com.businessplatform.automation.domain.RuleModels.NoticeView;
import com.businessplatform.automation.domain.RuleModels.RuleDraft;
import com.businessplatform.automation.domain.RuleModels.RuleView;
import com.businessplatform.automation.domain.RuleModels.RunView;
import com.businessplatform.automation.domain.RuleModels.Trigger;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class RuleController {

    private final BusinessAccess access;
    private final RuleUseCases rules;

    RuleController(BusinessAccess access, RuleUseCases rules) {
        this.access = access;
        this.rules = rules;
    }

    record RuleRequest(@NotBlank @Size(max = 80) String name, @NotNull Trigger trigger, @Size(max = 3) List<@NotNull Condition> conditions, ActionKind action, boolean enabled) {

        RuleDraft toDraft() {
            return new RuleDraft(name, trigger, conditions == null ? List.of() : conditions, action == null ? ActionKind.NOTIFY : action, enabled);
        }
    }

    record RuleUpdateRequest(int version, @NotNull @Valid RuleRequest rule) {}

    @GetMapping("/automation-rules")
    List<RuleView> list(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return rules.rules(access.enter(person, businessId));
    }

    @PostMapping("/automation-rules")
    @ResponseStatus(HttpStatus.CREATED)
    RuleView create(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody RuleRequest request) {
        return rules.create(access.enter(person, businessId), request.toDraft());
    }

    @PutMapping("/automation-rules/{ruleId}")
    RuleView update(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID ruleId, @Valid @RequestBody RuleUpdateRequest request) {
        return rules.update(access.enter(person, businessId), ruleId, request.version(), request.rule().toDraft());
    }

    @DeleteMapping("/automation-rules/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID ruleId) {
        rules.delete(access.enter(person, businessId), ruleId);
    }

    @GetMapping("/automation-runs")
    List<RunView> runs(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return rules.runs(access.enter(person, businessId));
    }

    @GetMapping("/automation-notices")
    List<NoticeView> notices(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return rules.notices(access.enter(person, businessId));
    }
}
