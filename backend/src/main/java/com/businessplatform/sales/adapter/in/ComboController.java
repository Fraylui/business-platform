package com.businessplatform.sales.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.application.ComboUseCases;
import com.businessplatform.sales.domain.ComboModels.ComboRequest;
import com.businessplatform.sales.domain.ComboModels.ComboView;
import com.businessplatform.team.BusinessAccess;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The groups of a menu and the options of each. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}/products/{productId}/combo")
class ComboController {

    private final BusinessAccess access;
    private final ComboUseCases combos;

    ComboController(BusinessAccess access, ComboUseCases combos) {
        this.access = access;
        this.combos = combos;
    }

    @GetMapping
    ComboView combo(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return combos.combo(access.enter(person, businessId), productId);
    }

    @PutMapping
    ComboView replace(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId,
                      @RequestBody ComboRequest request) {
        return combos.replace(access.enter(person, businessId), productId, request);
    }
}
