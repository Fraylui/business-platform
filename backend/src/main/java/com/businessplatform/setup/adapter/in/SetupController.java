package com.businessplatform.setup.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.setup.application.SetupUseCases;
import com.businessplatform.setup.domain.SetupModels.SetupChange;
import com.businessplatform.setup.domain.SetupModels.SetupView;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class SetupController {

    private final BusinessAccess access;
    private final SetupUseCases setup;

    SetupController(BusinessAccess access, SetupUseCases setup) {
        this.access = access;
        this.setup = setup;
    }

    /** Fields left out keep their value, so one step can be marked without touching the others. */
    record SetupRequest(Boolean worksAlone, Boolean cashConfirmed, Boolean dismissed) {}

    @GetMapping("/setup")
    SetupView view(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return setup.view(access.require(person, businessId, Permission.BUSINESS_CONFIGURE));
    }

    @PutMapping("/setup")
    SetupView change(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestBody SetupRequest request) {
        return setup.change(
                access.require(person, businessId, Permission.BUSINESS_CONFIGURE),
                new SetupChange(request.worksAlone(), request.cashConfirmed(), request.dismissed()));
    }
}
