package com.businessplatform.backoffice.adapter.in;

import com.businessplatform.backoffice.application.BackofficeUseCases;
import com.businessplatform.backoffice.application.BackofficeUseCases.PanelBusinessDetail;
import com.businessplatform.backoffice.application.BackofficeUseCases.PanelBusiness;
import com.businessplatform.backoffice.application.BackofficeUseCases.PlatformOverview;
import com.businessplatform.backoffice.application.BackofficeUseCases.SubscriptionPaymentRequest;
import com.businessplatform.backoffice.application.BackofficeUseCases.SubscriptionTermsRequest;
import com.businessplatform.backoffice.application.port.BackofficeStore.PlatformSettings;
import com.businessplatform.backoffice.domain.SubscriptionStatus;
import com.businessplatform.category.PaidExtra;
import com.businessplatform.identity.AuthenticatedPerson;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The internal panel. Only operators with two-step verification get past the first check; others see a 404. */
@RestController
@RequestMapping("/api/v1/backoffice")
class BackofficeController {

    private final BackofficeUseCases backoffice;

    BackofficeController(BackofficeUseCases backoffice) {
        this.backoffice = backoffice;
    }

    record BusinessHoldRequest(String reason) {}

    @GetMapping("/me")
    BackofficeUseCases.OperatorCheck me(@AuthenticationPrincipal AuthenticatedPerson person) {
        return backoffice.check(person);
    }

    @GetMapping("/overview")
    PlatformOverview overview(@AuthenticationPrincipal AuthenticatedPerson person) {
        return backoffice.overview(person);
    }

    @GetMapping("/businesses")
    List<PanelBusiness> businesses(@AuthenticationPrincipal AuthenticatedPerson person, @RequestParam(required = false) String query,
                                  @RequestParam(required = false) SubscriptionStatus status) {
        return backoffice.businesses(person, query, status);
    }

    @GetMapping("/businesses/{businessId}")
    PanelBusinessDetail business(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return backoffice.business(person, businessId);
    }

    @PostMapping("/businesses/{businessId}/payments")
    PanelBusinessDetail pay(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestBody SubscriptionPaymentRequest request) {
        return backoffice.recordPayment(person, businessId, request);
    }

    @PutMapping("/businesses/{businessId}/terms")
    PanelBusinessDetail terms(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestBody SubscriptionTermsRequest request) {
        return backoffice.saveTerms(person, businessId, request);
    }

    @PutMapping("/businesses/{businessId}/extras/{extra}")
    PanelBusinessDetail grant(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable PaidExtra extra) {
        return backoffice.setExtra(person, businessId, extra, true);
    }

    @DeleteMapping("/businesses/{businessId}/extras/{extra}")
    PanelBusinessDetail revoke(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable PaidExtra extra) {
        return backoffice.setExtra(person, businessId, extra, false);
    }

    record BranchesRequest(@Min(1) @Max(50) int branches) {}

    @PutMapping("/businesses/{businessId}/branches")
    PanelBusinessDetail branches(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody BranchesRequest request) {
        return backoffice.setBranches(person, businessId, request.branches());
    }

    @PutMapping("/businesses/{businessId}/hold")
    PanelBusinessDetail hold(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestBody BusinessHoldRequest request) {
        return backoffice.hold(person, businessId, request.reason());
    }

    @DeleteMapping("/businesses/{businessId}/hold")
    PanelBusinessDetail release(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return backoffice.release(person, businessId);
    }

    @GetMapping("/settings")
    PlatformSettings settings(@AuthenticationPrincipal AuthenticatedPerson person) {
        return backoffice.settings(person);
    }

    @PutMapping("/settings")
    PlatformSettings saveSettings(@AuthenticationPrincipal AuthenticatedPerson person, @RequestBody PlatformSettings settings) {
        return backoffice.saveSettings(person, settings);
    }
}
