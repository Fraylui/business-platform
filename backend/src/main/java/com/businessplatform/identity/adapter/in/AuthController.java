package com.businessplatform.identity.adapter.in;

import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.SessionCookie;
import com.businessplatform.identity.SessionService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final IdentityService identity;
    private final SessionService sessions;
    private final AccountRecoveryService recovery;

    AuthController(IdentityService identity, SessionService sessions, AccountRecoveryService recovery) {
        this.identity = identity;
        this.sessions = sessions;
        this.recovery = recovery;
    }

    record LoginRequest(@NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone, @NotBlank @Size(max = 128) String password) {}

    record ChangePasswordRequest(@NotBlank @Size(max = 128) String currentPassword, @NotBlank @Size(max = 128) String newPassword) {}

    record ResetRequest(@NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone) {}

    record ResetConfirmation(@NotBlank @Size(max = 128) String token, @NotBlank @Size(max = 128) String newPassword) {}

    record EmailChange(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 128) String currentPassword) {}

    record EmailConfirmation(@NotBlank @Size(max = 128) String token) {}

    @PostMapping("/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        var personId = identity.authenticate(request.phone(), request.password());
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookie.issue(sessions.start(personId)));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal AuthenticatedPerson person, HttpServletResponse response) {
        sessions.revoke(person.sessionId());
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookie.clear());
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody ChangePasswordRequest request) {
        identity.changePassword(person, request.currentPassword(), request.newPassword());
    }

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
