package com.businessplatform.identity.adapter.in;

import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.SessionCookie;
import com.businessplatform.identity.SessionService;
import com.businessplatform.identity.TwoStepService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
    private final TwoStepService twoStep;

    AuthController(IdentityService identity, SessionService sessions, AccountRecoveryService recovery, TwoStepService twoStep) {
        this.identity = identity;
        this.sessions = sessions;
        this.recovery = recovery;
        this.twoStep = twoStep;
    }

    record LoginRequest(@NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone, @NotBlank @Size(max = 128) String password) {}

    record ChangePasswordRequest(@NotBlank @Size(max = 128) String currentPassword, @NotBlank @Size(max = 128) String newPassword) {}

    record ResetRequest(@NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone) {}

    record ResetConfirmation(@NotBlank @Size(max = 128) String token, @NotBlank @Size(max = 128) String newPassword) {}

    record EmailChange(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 128) String currentPassword) {}

    record EmailConfirmation(@NotBlank @Size(max = 128) String token) {}

    record TwoStepChallenge(String challengeToken) {}

    record TwoStepLogin(@NotBlank @Size(max = 128) String challengeToken, @NotBlank @Size(max = 40) String code) {}

    record TwoStepSetup(@NotBlank @Size(max = 128) String currentPassword) {}

    record TwoStepConfirmation(@NotBlank @Pattern(regexp = "^[0-9]{6}$") String code) {}

    record TwoStepDisable(@NotBlank @Size(max = 128) String currentPassword, @NotBlank @Size(max = 40) String code) {}

    record RecoveryCodeList(List<String> recoveryCodes) {}

    @PostMapping("/login")
    @ApiResponse(responseCode = "204", description = "Session opened")
    @ApiResponse(
            responseCode = "202",
            description = "The second step is required",
            content = @Content(schema = @Schema(implementation = TwoStepChallenge.class)))
    ResponseEntity<TwoStepChallenge> login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        var personId = identity.authenticate(request.phone(), request.password());
        var challenge = twoStep.startChallenge(personId);
        if (challenge.isPresent()) {
            return ResponseEntity.accepted().body(new TwoStepChallenge(challenge.get()));
        }
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookie.issue(sessions.start(personId)));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/login/two-step")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completeLogin(@Valid @RequestBody TwoStepLogin request, HttpServletResponse response) {
        var personId = twoStep.completeChallenge(request.challengeToken(), request.code());
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookie.issue(sessions.start(personId)));
    }

    @PostMapping("/two-step/setup")
    TwoStepService.Enrollment beginTwoStep(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody TwoStepSetup request) {
        return twoStep.beginSetup(person, request.currentPassword());
    }

    @PostMapping("/two-step/confirm")
    RecoveryCodeList confirmTwoStep(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody TwoStepConfirmation request) {
        return new RecoveryCodeList(twoStep.confirmSetup(person, request.code()));
    }

    @PostMapping("/two-step/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableTwoStep(@AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody TwoStepDisable request) {
        twoStep.disable(person, request.currentPassword(), request.code());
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
