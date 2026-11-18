package com.businessplatform.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AccountRecoveryController {

    private final AccountRecoveryService recovery;

    AccountRecoveryController(AccountRecoveryService recovery) {
        this.recovery = recovery;
    }

    record ResetRequest(@NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone) {}

    record ResetConfirmation(@NotBlank @Size(max = 128) String token, @NotBlank @Size(max = 128) String newPassword) {}

    record EmailChange(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 128) String currentPassword) {}

    record EmailConfirmation(@NotBlank @Size(max = 128) String token) {}

    @PostMapping("/password-reset/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestReset(@Valid @RequestBody ResetRequest request) {
        recovery.requestPasswordReset(request.phone());
    }

    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirmReset(@Valid @RequestBody ResetConfirmation request) {
        recovery.confirmPasswordReset(request.token(), request.newPassword());
    }

    @PostMapping("/email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void changeEmail(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody EmailChange request) {
        recovery.requestEmailChange(person, request.currentPassword(), request.email());
    }

    @PostMapping("/email/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirmEmail(@Valid @RequestBody EmailConfirmation request) {
        recovery.confirmEmail(request.token());
    }
}
