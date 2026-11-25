package com.businessplatform.customer.adapter.in;

import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.common.DomainException;
import com.businessplatform.customer.application.CreditUseCases;
import com.businessplatform.customer.application.CustomerUseCases;
import com.businessplatform.customer.domain.CustomerModels.CreditStatement;
import com.businessplatform.customer.domain.CustomerModels.CreditWalletPending;
import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerName;
import com.businessplatform.customer.domain.CustomerModels.CustomerRequirements;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import com.businessplatform.customer.domain.CustomerModels.DocumentType;
import com.businessplatform.customer.domain.CustomerModels.PaymentDraft;
import com.businessplatform.customer.domain.CustomerModels.PaymentResult;
import com.businessplatform.customer.domain.CustomerModels.Requirement;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class CustomerController {

    /** How the list of customers is ordered. */
    enum CustomerOrder {
        NAME,
        DEBT_HIGH
    }

    private final BusinessAccess access;
    private final CustomerUseCases customers;
    private final CreditUseCases credit;
    private final IdempotencyGuard idempotency;

    CustomerController(BusinessAccess access, CustomerUseCases customers, CreditUseCases credit, IdempotencyGuard idempotency) {
        this.access = access;
        this.customers = customers;
        this.credit = credit;
        this.idempotency = idempotency;
    }

    /** A Yape or Plin payment waits for review unless the person saw it arrive on the business phone. */
    record PaymentRequest(
            @NotNull UUID branchId, @NotNull Method method, @Positive @Max(100_000_000L) long amountCents, @Size(max = 200) String note, Boolean walletConfirmed) {}

    record CreditWalletReviewRequest(boolean received, @Size(max = 200) String note) {}

    record NameRequest(
            @Size(max = 60) String firstNames,
            @Size(max = 40) String paternalSurname,
            @Size(max = 40) String maternalSurname,
            @Size(max = 120) String legalName,
            @Size(max = 80) String tradeName) {}

    record CustomerRequest(
            CustomerKind kind,
            @NotNull @Valid NameRequest name,
            @Size(max = 20) String phone,
            DocumentType documentType,
            @Size(max = 20) String documentNumber,
            @Size(max = 200) String note,
            @PositiveOrZero @Max(100_000_000L) Long creditLimitCents,
            @Size(max = 200) String address,
            UUID customerTypeId) {

        CustomerDraft toDraft() {
            return new CustomerDraft(
                    kind, new CustomerName(name.firstNames(), name.paternalSurname(), name.maternalSurname(), name.legalName(), name.tradeName()), phone,
                    documentType, documentNumber, note, creditLimitCents, address, customerTypeId);
        }
    }

    record CustomerUpdateRequest(@Positive int version, @NotNull @Valid CustomerRequest customer) {}

    record CreatedCustomer(UUID id) {}

    @GetMapping("/customers")
    List<CustomerSummary> search(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestParam(required = false) @Size(max = 80) String search,
            @RequestParam(defaultValue = "false") boolean owing,
            @RequestParam(defaultValue = "NAME") CustomerOrder sort,
            @RequestParam(required = false) UUID customerTypeId) {
        return customers.search(access.enter(person, businessId), search, owing, sort == CustomerOrder.DEBT_HIGH, customerTypeId);
    }

    @PostMapping("/customers")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedCustomer create(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CustomerRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "customer.create", request, CreatedCustomer.class,
                () -> new CreatedCustomer(customers.create(context, request.toDraft())));
    }

    record RequirementsRequest(@NotNull Requirement phone, @NotNull Requirement document, @NotNull Requirement address) {}

    @GetMapping("/customer-requirements")
    CustomerRequirements requirements(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return customers.requirements(access.enter(person, businessId));
    }

    @PutMapping("/customer-requirements")
    CustomerRequirements changeRequirements(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId,
                                            @Valid @RequestBody RequirementsRequest request) {
        return customers.changeRequirements(access.enter(person, businessId),
                new CustomerRequirements(request.phone(), request.document(), request.address()));
    }

    @GetMapping("/customers/{customerId}")
    CustomerDetail detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID customerId) {
        return customers.detail(access.enter(person, businessId), customerId);
    }

    @PutMapping("/customers/{customerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID customerId,
            @Valid @RequestBody CustomerUpdateRequest request) {
        customers.update(access.enter(person, businessId), customerId, request.version(), request.customer().toDraft());
    }

    @GetMapping("/customers/{customerId}/credit")
    CreditStatement statement(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID customerId) {
        return credit.statement(access.enter(person, businessId), customerId);
    }

    @PostMapping("/customers/{customerId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentResult pay(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID customerId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody PaymentRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "customer.pay", request, PaymentResult.class,
                () -> credit.pay(context, customerId, new PaymentDraft(request.branchId(), request.method(), request.amountCents(), request.note(), Boolean.TRUE.equals(request.walletConfirmed()))));
    }

    @GetMapping("/branches/{branchId}/credit-wallet-reviews")
    List<CreditWalletPending> walletsPending(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return credit.walletsPending(access.enter(person, businessId), branchId);
    }

    @PostMapping("/credit-payments/{movementId}/wallet-review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reviewWallet(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID movementId,
            @Valid @RequestBody CreditWalletReviewRequest request) {
        credit.reviewWallet(access.enter(person, businessId), movementId, request.received(), request.note());
    }
}
