package com.businessplatform.taxregistry.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.taxregistry.RucRegistry;
import com.businessplatform.taxregistry.RucRegistry.Taxpayer;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A RUC typed while saving a customer, answered from SUNAT's public registry: the legal name and the tax address. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class RucController {

    private final BusinessAccess access;
    private final RucRegistry registry;

    RucController(BusinessAccess access, RucRegistry registry) {
        this.access = access;
        this.registry = registry;
    }

    @GetMapping("/ruc/{ruc}")
    Taxpayer find(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String ruc) {
        var context = access.enter(person, businessId);
        if (!context.owner() && !context.has(Permission.SALES_SELL) && !context.has(Permission.CREDIT_AUTHORIZE)) {
            throw DomainException.forbidden();
        }
        return registry.find(ruc).orElseThrow(() -> new DomainException(DomainException.Kind.NOT_FOUND, "RUC_NOT_ACTIVE",
                "Ese RUC no está activo en SUNAT o no existe. Revisa los números."));
    }
}
