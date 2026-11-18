package com.businessplatform.identity;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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

    AuthController(IdentityService identity, SessionService sessions) {
        this.identity = identity;
        this.sessions = sessions;
    }

    record LoginRequest(
            @NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone,
            @NotBlank @Size(max = 128) String password) {}

    record ChangePasswordRequest(
            @NotBlank @Size(max = 128) String currentPassword,
            @NotBlank @Size(max = 128) String newPassword) {}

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
    void changePassword(
            @AuthenticationPrincipal AuthenticatedPerson person, @Valid @RequestBody ChangePasswordRequest request) {
        identity.changePassword(person, request.currentPassword(), request.newPassword());
    }
}
