package com.businessplatform.alert.adapter.in;

import com.businessplatform.alert.application.PushUseCases;
import com.businessplatform.identity.AuthenticatedPerson;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Notifications belong to the person, on each device where they allowed them, not to a business. */
@RestController
@RequestMapping("/api/v1/push")
class PushController {

    private final PushUseCases push;

    PushController(PushUseCases push) {
        this.push = push;
    }

    record PushKey(String publicKey) {}

    record PushKeysRequest(@NotBlank @Size(max = 120) String p256dh, @NotBlank @Size(max = 60) String auth) {}

    record PushSubscriptionRequest(@NotBlank @Size(max = 1000) String endpoint, @NotNull @Valid PushKeysRequest keys) {}

    record PushRemovalRequest(@NotBlank @Size(max = 1000) String endpoint) {}

    @GetMapping("/key")
    PushKey key(@AuthenticationPrincipal AuthenticatedPerson person) {
        return new PushKey(push.publicKey());
    }

    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void subscribe(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody PushSubscriptionRequest request) {
        push.subscribe(person.personId(), request.endpoint(), request.keys().p256dh(), request.keys().auth());
    }

    @PostMapping("/subscription-removals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unsubscribe(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody PushRemovalRequest request) {
        push.unsubscribe(person.personId(), request.endpoint());
    }
}
