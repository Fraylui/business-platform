package com.businessplatform.sales.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.application.DiningTableUseCases;
import com.businessplatform.sales.domain.DiningTableModels.TableLayout;
import com.businessplatform.sales.domain.DiningTableModels.TableView;
import com.businessplatform.team.BusinessAccess;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The tables of a branch and how they are laid out. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}/branches/{branchId}/tables")
class DiningTableController {

    private final BusinessAccess access;
    private final DiningTableUseCases tables;

    DiningTableController(BusinessAccess access, DiningTableUseCases tables) {
        this.access = access;
        this.tables = tables;
    }

    @GetMapping
    List<TableView> tables(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return tables.tables(access.enter(person, businessId), branchId);
    }

    @PutMapping
    List<TableView> layout(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                           @RequestBody TableLayout layout) {
        return tables.saveLayout(access.enter(person, businessId), branchId, layout);
    }
}
