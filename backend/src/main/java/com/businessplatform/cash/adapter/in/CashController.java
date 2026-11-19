package com.businessplatform.cash.adapter.in;

import com.businessplatform.cash.application.CashUseCases;
import com.businessplatform.cash.domain.CashModels.CashCountView;
import com.businessplatform.cash.domain.CashModels.CashDay;
import com.businessplatform.cash.domain.CashModels.CashMode;
import com.businessplatform.cash.domain.CashModels.CashStatus;
import com.businessplatform.cash.domain.CashModels.DayMovement;
import com.businessplatform.cash.domain.CashModels.ManualMovement;
import com.businessplatform.cash.domain.CashModels.RegisterView;
import com.businessplatform.cash.domain.CashModels.SessionView;
import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class CashController {

    private static final long MAX_CENTS = 100_000_000_000L;

    private final BusinessAccess access;
    private final CashUseCases cash;
    private final IdempotencyGuard idempotency;

    CashController(BusinessAccess access, CashUseCases cash, IdempotencyGuard idempotency) {
        this.access = access;
        this.cash = cash;
        this.idempotency = idempotency;
    }

    record CashModeRequest(@NotNull CashMode mode) {}

    record RegisterRequest(@NotBlank @Size(max = 40) String name) {}

    record OpenSessionRequest(UUID registerId, @PositiveOrZero @Max(MAX_CENTS) long openingCents) {}

    record ManualMovementRequest(
            @NotNull ManualMovement type, @Positive @Max(MAX_CENTS) long amountCents, @NotBlank @Size(max = 200) String note) {}

    record CloseSessionRequest(@PositiveOrZero @Max(MAX_CENTS) long countedCents, @Size(max = 200) String note) {}

    record DayMovementRequest(@NotNull DayMovement type, @Positive @Max(MAX_CENTS) long amountCents, @Size(max = 200) String note) {}

    record CashCountRequest(@PositiveOrZero @Max(MAX_CENTS) long countedCents, @Size(max = 200) String note) {}

    /** Answers with an empty body, so a retry can be stored like any other result. */
    record Recorded(boolean recorded) {}

    @GetMapping("/branches/{branchId}/cash-day")
    CashDay day(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return cash.day(access.enter(person, businessId), branchId);
    }

    @PostMapping("/branches/{branchId}/cash-day-movements")
    @ResponseStatus(HttpStatus.CREATED)
    Recorded recordDayMovement(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody DayMovementRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "cash.record-day-movement", request, Recorded.class, () -> {
            cash.recordDayMovement(context, branchId, request.type(), request.amountCents(), request.note());
            return new Recorded(true);
        });
    }

    @PostMapping("/branches/{branchId}/cash-counts")
    @ResponseStatus(HttpStatus.CREATED)
    CashCountView countDay(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CashCountRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "cash.count-day", request, CashCountView.class,
                () -> cash.countDay(context, branchId, request.countedCents(), request.note()));
    }

    @GetMapping("/branches/{branchId}/cash-status")
    CashStatus status(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return cash.status(access.enter(person, businessId), branchId);
    }

    @PutMapping("/branches/{branchId}/cash-mode")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeMode(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @Valid @RequestBody CashModeRequest request) {
        cash.changeMode(access.require(person, businessId, Permission.BUSINESS_CONFIGURE), branchId, request.mode());
    }

    @PostMapping("/branches/{branchId}/cash-registers")
    @ResponseStatus(HttpStatus.CREATED)
    RegisterView createRegister(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody RegisterRequest request) {
        var context = access.require(person, businessId, Permission.BUSINESS_CONFIGURE);
        return idempotency.run(businessId, person.personId(), requireKey(key), "cash.create-register", request, RegisterView.class,
                () -> cash.createRegister(context, branchId, request.name()));
    }

    @PostMapping("/branches/{branchId}/cash-sessions")
    @ResponseStatus(HttpStatus.CREATED)
    SessionView open(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody OpenSessionRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "cash.open-session", request, SessionView.class,
                () -> cash.open(context, branchId, request.registerId(), request.openingCents()));
    }

    @GetMapping("/cash-sessions/{sessionId}")
    SessionView detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID sessionId) {
        return cash.detail(access.enter(person, businessId), sessionId);
    }

    @PostMapping("/cash-sessions/{sessionId}/movements")
    @ResponseStatus(HttpStatus.CREATED)
    SessionView recordMovement(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID sessionId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ManualMovementRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "cash.record-movement", request, SessionView.class,
                () -> cash.recordManual(context, sessionId, request.type(), request.amountCents(), request.note()));
    }

    @PostMapping("/cash-sessions/{sessionId}/close")
    SessionView close(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID sessionId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CloseSessionRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), requireKey(key), "cash.close-session", request, SessionView.class,
                () -> cash.close(context, sessionId, request.countedCents(), request.note()));
    }

    /** A retry after a lost connection must never move money twice. */
    private static String requireKey(String key) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        return key;
    }
}
