package com.businessplatform.category.adapter.in;

import com.businessplatform.category.application.CategoryUseCases;
import com.businessplatform.category.domain.BrandAccent;
import com.businessplatform.category.domain.BusinessCapability;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class CategoryController {

    private final CategoryUseCases categories;
    private final BusinessAccess access;

    CategoryController(CategoryUseCases categories, BusinessAccess access) {
        this.categories = categories;
        this.access = access;
    }

    record CategoryView(String code, String group, String name, List<String> keywords) {}

    record EnabledCapabilities(Set<BusinessCapability> enabled) {}

    record CapabilitiesRequest(@NotNull Set<@NotNull BusinessCapability> enabled) {}

    record AppearanceView(BrandAccent accent) {}

    record AppearanceRequest(@NotNull BrandAccent accent) {}

    @GetMapping("/business-categories")
    ResponseEntity<List<CategoryView>> categories() {
        var views = categories.categories().stream()
                .map(category -> new CategoryView(category.code(), category.group(), category.name(), category.keywords()))
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic()).body(views);
    }

    @GetMapping("/businesses/{businessId}/capabilities")
    EnabledCapabilities capabilities(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return new EnabledCapabilities(categories.capabilities(access.enter(person, businessId)));
    }

    @PutMapping("/businesses/{businessId}/capabilities")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeCapabilities(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @Valid @RequestBody CapabilitiesRequest request) {
        categories.changeCapabilities(access.require(person, businessId, Permission.BUSINESS_CONFIGURE), request.enabled());
    }

    @GetMapping("/businesses/{businessId}/appearance")
    AppearanceView appearance(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return new AppearanceView(categories.accent(access.enter(person, businessId)));
    }

    @PutMapping("/businesses/{businessId}/appearance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeAppearance(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @Valid @RequestBody AppearanceRequest request) {
        categories.changeAccent(access.require(person, businessId, Permission.BUSINESS_CONFIGURE), request.accent());
    }
}
