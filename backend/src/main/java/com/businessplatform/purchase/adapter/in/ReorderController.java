package com.businessplatform.purchase.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.purchase.application.ReorderUseCases;
import com.businessplatform.purchase.domain.ReorderModels.ReorderList;
import com.businessplatform.team.BusinessAccess;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What to buy again at a branch, grouped by supplier. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class ReorderController {

    private final BusinessAccess access;
    private final ReorderUseCases reorders;

    ReorderController(BusinessAccess access, ReorderUseCases reorders) {
        this.access = access;
        this.reorders = reorders;
    }

    @GetMapping("/branches/{branchId}/reorder")
    ReorderList reorder(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam(defaultValue = "14") int days) {
        return reorders.suggestions(access.enter(person, businessId), branchId, days);
    }
}
