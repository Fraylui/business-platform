package com.businessplatform.backoffice.adapter.in;

import com.businessplatform.backoffice.application.BackofficeUseCases;
import com.businessplatform.backoffice.application.BackofficeUseCases.SubscriptionNotice;
import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.tenancy.TenancyService;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a business's own people are told about paying: the owner always, and everyone while the business is held, since
 * then they cannot work and need to know how to pay. Other members get nothing.
 */
@RestController
class SubscriptionNoticeController {

    private final BackofficeUseCases backoffice;
    private final TenancyService tenancy;
    private final BusinessAccess access;

    SubscriptionNoticeController(BackofficeUseCases backoffice, TenancyService tenancy, BusinessAccess access) {
        this.backoffice = backoffice;
        this.tenancy = tenancy;
        this.access = access;
    }

    @GetMapping("/api/v1/businesses/{businessId}/subscription")
    ResponseEntity<SubscriptionNotice> notice(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return switch (tenancy.membership(businessId, person.personId())) {
            case NONE -> throw DomainException.notFound();
            case HELD -> ResponseEntity.ok(backoffice.notice(businessId));
            case OPEN -> access.enter(person, businessId).owner() ? ResponseEntity.ok(backoffice.notice(businessId)) : ResponseEntity.noContent().build();
        };
    }
}
