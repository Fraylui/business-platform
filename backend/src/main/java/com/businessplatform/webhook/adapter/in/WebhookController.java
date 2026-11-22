package com.businessplatform.webhook.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.webhook.application.WebhookUseCases;
import com.businessplatform.webhook.application.WebhookUseCases.Created;
import com.businessplatform.webhook.application.WebhookUseCases.TestResult;
import com.businessplatform.webhook.application.port.WebhookStore.Delivery;
import com.businessplatform.webhook.application.port.WebhookStore.Endpoint;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class WebhookController {

    private final BusinessAccess access;
    private final WebhookUseCases webhooks;

    WebhookController(BusinessAccess access, WebhookUseCases webhooks) {
        this.access = access;
        this.webhooks = webhooks;
    }

    record WebhookRequest(@NotBlank @Size(max = 500) String url, @NotNull @Size(min = 1, max = 10) List<@NotBlank String> eventTypes) {}

    record EnabledRequest(boolean enabled) {}

    @GetMapping("/webhooks")
    List<Endpoint> list(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return webhooks.endpoints(access.enter(person, businessId));
    }

    @PostMapping("/webhooks")
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody WebhookRequest request) {
        return webhooks.create(access.enter(person, businessId), request.url(), request.eventTypes());
    }

    @PutMapping("/webhooks/{webhookId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enabled(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID webhookId, @RequestBody EnabledRequest request) {
        webhooks.setEnabled(access.enter(person, businessId), webhookId, request.enabled());
    }

    @DeleteMapping("/webhooks/{webhookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID webhookId) {
        webhooks.delete(access.enter(person, businessId), webhookId);
    }

    @PostMapping("/webhooks/{webhookId}/test")
    TestResult test(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID webhookId) {
        return webhooks.test(access.enter(person, businessId), webhookId);
    }

    @GetMapping("/webhook-deliveries")
    List<Delivery> deliveries(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return webhooks.deliveries(access.enter(person, businessId));
    }
}
