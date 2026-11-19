package com.businessplatform.commission.adapter.in;

import com.businessplatform.commission.application.CommissionUseCases;
import com.businessplatform.commission.application.CommissionUseCases.PaymentResult;
import com.businessplatform.commission.domain.CommissionModels.CommissionBase;
import com.businessplatform.commission.domain.CommissionModels.CommissionPeriod;
import com.businessplatform.commission.domain.CommissionModels.CommissionSettings;
import com.businessplatform.commission.domain.CommissionModels.CommissionSummary;
import com.businessplatform.commission.domain.CommissionModels.PayMethod;
import com.businessplatform.commission.domain.CommissionModels.PayRequest;
import com.businessplatform.commission.domain.CommissionModels.PersonDetail;
import com.businessplatform.commission.domain.CommissionModels.ProductGoesTo;
import com.businessplatform.commission.domain.CommissionModels.RuleChange;
import com.businessplatform.commission.domain.CommissionModels.RuleKind;
import com.businessplatform.commission.domain.CommissionModels.RuleView;
import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class CommissionController {

    private final BusinessAccess access;
    private final CommissionUseCases commissions;
    private final IdempotencyGuard idempotency;

    CommissionController(BusinessAccess access, CommissionUseCases commissions, IdempotencyGuard idempotency) {
        this.access = access;
        this.commissions = commissions;
        this.idempotency = idempotency;
    }

    record CommissionSettingsRequest(@NotNull CommissionBase base, @NotNull ProductGoesTo productGoesTo, boolean recordPayments, @NotNull CommissionPeriod period) {}

    /** {@code percent} for a percentage, {@code amountCents} per unit for a fixed amount, neither to remove the rule. */
    record CommissionRuleRequest(
            UUID personId, @NotNull RuleKind kind, @DecimalMin("0") @DecimalMax("1000") BigDecimal percent, @Positive @Max(100_000_000L) Long amountCents) {}

    record CommissionPaymentRequest(
            @NotNull UUID personId, @NotNull UUID branchId, @NotNull PayMethod method, @Positive @Max(100_000_000_000L) long amountCents,
            @Size(max = 200) String note) {}

    @GetMapping("/commission-settings")
    CommissionSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return commissions.settings(access.enter(person, businessId));
    }

    @PutMapping("/commission-settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeSettings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody CommissionSettingsRequest request) {
        commissions.changeSettings(
                access.enter(person, businessId), new CommissionSettings(request.base(), request.productGoesTo(), request.recordPayments(), request.period()));
    }

    @GetMapping("/products/{productId}/commission-rules")
    List<RuleView> rules(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return commissions.rules(access.enter(person, businessId), productId);
    }

    @PutMapping("/products/{productId}/commission-rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeRule(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID productId,
            @Valid @RequestBody CommissionRuleRequest request) {
        commissions.changeRule(access.enter(person, businessId), productId, new RuleChange(request.personId(), request.kind(), request.percent(), request.amountCents()));
    }

    @GetMapping("/commissions")
    CommissionSummary summary(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return commissions.summary(access.enter(person, businessId), from, to);
    }

    @GetMapping("/commissions/people/{personId}")
    PersonDetail detail(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID personId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return commissions.detail(access.enter(person, businessId), personId, from, to);
    }

    @PostMapping("/commission-payments")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentResult pay(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CommissionPaymentRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(
                businessId, person.personId(), key, "commissions.pay", request, PaymentResult.class,
                () -> commissions.pay(context, new PayRequest(request.personId(), request.branchId(), request.method(), request.amountCents(), request.note())));
    }
}
