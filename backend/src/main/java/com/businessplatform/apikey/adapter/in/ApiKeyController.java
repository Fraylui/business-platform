package com.businessplatform.apikey.adapter.in;

import com.businessplatform.apikey.ApiScope;
import com.businessplatform.apikey.application.ApiKeyUseCases;
import com.businessplatform.apikey.application.ApiKeyUseCases.CreatedKey;
import com.businessplatform.apikey.application.port.ApiKeyStore.KeyView;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Where the owner manages keys, signed in as usual; the keys themselves are used on the public API. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class ApiKeyController {

    private final BusinessAccess access;
    private final ApiKeyUseCases keys;

    ApiKeyController(BusinessAccess access, ApiKeyUseCases keys) {
        this.access = access;
        this.keys = keys;
    }

    record KeyRequest(@NotBlank @Size(max = 60) String name, @NotNull @Size(min = 1, max = 5) List<@NotNull ApiScope> scopes) {}

    @GetMapping("/api-keys")
    List<KeyView> list(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return keys.keys(access.enter(person, businessId));
    }

    @PostMapping("/api-keys")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedKey create(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody KeyRequest request) {
        return keys.create(access.enter(person, businessId), request.name(), request.scopes());
    }

    @DeleteMapping("/api-keys/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID keyId) {
        keys.revoke(access.enter(person, businessId), keyId);
    }
}
