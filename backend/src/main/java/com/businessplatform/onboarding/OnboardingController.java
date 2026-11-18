package com.businessplatform.onboarding;

import com.businessplatform.category.BusinessCategories;
import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.SessionCookie;
import com.businessplatform.identity.SessionService;
import com.businessplatform.team.BusinessPreparation;
import com.businessplatform.tenancy.TenancyService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Creates a business, its private database and its owner in one guided step. */
@RestController
@RequestMapping("/api/v1/onboarding")
class OnboardingController {

    private static final Logger log = LoggerFactory.getLogger(OnboardingController.class);

    private final IdentityService identity;
    private final SessionService sessions;
    private final TenancyService tenancy;
    private final BusinessPreparation preparation;
    private final BusinessCategories categories;
    private final AccountRecoveryService recovery;
    private final int maximumRegistrationsPerHour;

    OnboardingController(
            IdentityService identity,
            SessionService sessions,
            TenancyService tenancy,
            BusinessPreparation preparation,
            BusinessCategories categories,
            AccountRecoveryService recovery,
            @Value("${platform.onboarding.maximum-registrations-per-hour:30}") int maximumRegistrationsPerHour) {
        this.identity = identity;
        this.sessions = sessions;
        this.tenancy = tenancy;
        this.preparation = preparation;
        this.categories = categories;
        this.recovery = recovery;
        this.maximumRegistrationsPerHour = maximumRegistrationsPerHour;
    }

    record RegisterBusiness(
            @NotBlank @Size(max = 120) String tradeName,
            @NotBlank @Pattern(regexp = "^[0-9]{6}$") String districtCode,
            @NotNull @Size(max = 20) List<@NotBlank @Size(max = 60) String> categoryCodes,
            @Size(max = 80) String otherActivity,
            @NotBlank @Size(max = 80) String ownerFirstNames,
            @NotBlank @Size(max = 60) String ownerPaternalSurname,
            @NotBlank @Size(max = 60) String ownerMaternalSurname,
            @NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone,
            @NotBlank @Size(max = 128) String password,
            @Email @Size(max = 254) String email) {}

    record RegisteredBusiness(UUID businessId) {}

    @PostMapping("/businesses")
    @ResponseStatus(HttpStatus.CREATED)
    RegisteredBusiness register(@Valid @RequestBody RegisterBusiness request, HttpServletResponse response) {
        // Each registration creates a database, so this public route needs a ceiling.
        if (tenancy.registrationsInTheLastHour() >= maximumRegistrationsPerHour) {
            throw new DomainException(
                    DomainException.Kind.TOO_MANY_REQUESTS, "REGISTRATION_BUSY", "Estamos recibiendo muchos registros. Inténtalo de nuevo en unos minutos.");
        }
        var otherActivity = request.otherActivity() == null || request.otherActivity().isBlank() ? null : request.otherActivity().strip();
        if (request.categoryCodes().isEmpty() && otherActivity == null) {
            throw new DomainException(DomainException.Kind.INVALID, "CATEGORY_REQUIRED", "Cuéntanos a qué se dedica tu negocio.");
        }
        categories.requireSelectable(request.categoryCodes());
        var ownerId = identity.register(
                new IdentityService.NewPerson(
                        request.ownerFirstNames(), request.ownerPaternalSurname(), request.ownerMaternalSurname(), request.phone()),
                request.password());
        UUID businessId = null;
        try {
            businessId = tenancy.reserve(
                    new TenancyService.NewBusiness(request.tradeName(), request.districtCode(), request.categoryCodes(), otherActivity), ownerId);
            tenancy.provision(businessId);
            preparation.prepareBusiness(businessId, identity.profile(ownerId));
            categories.applyStartingCapabilities(businessId, ownerId, request.categoryCodes());
            tenancy.activate(businessId);
        } catch (RuntimeException exception) {
            log.error("Business registration failed for tenant {}", businessId, exception);
            undo(businessId, ownerId);
            throw new DomainException(
                    DomainException.Kind.UNAVAILABLE, "BUSINESS_SETUP_FAILED", "No pudimos crear tu negocio. Inténtalo de nuevo en unos minutos.");
        }
        if (request.email() != null && !request.email().isBlank()) {
            recovery.startEmailVerification(ownerId, request.email());
        }
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookie.issue(sessions.start(ownerId)));
        return new RegisteredBusiness(businessId);
    }

    private void undo(UUID businessId, UUID ownerId) {
        try {
            if (businessId != null) {
                tenancy.discard(businessId);
            }
            identity.discardRegistration(ownerId);
        } catch (RuntimeException exception) {
            log.error("Could not clean up the failed registration of tenant {}", businessId, exception);
        }
    }
}
