package com.businessplatform.purchase.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.PartyFields.DocumentKind;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.purchase.application.SupplierUseCases;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDetail;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierKind;
import com.businessplatform.purchase.domain.SupplierModels.SupplierName;
import com.businessplatform.purchase.domain.SupplierModels.SupplierSummary;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
class SupplierController {

    private final BusinessAccess access;
    private final SupplierUseCases suppliers;
    private final IdempotencyGuard idempotency;

    SupplierController(BusinessAccess access, SupplierUseCases suppliers, IdempotencyGuard idempotency) {
        this.access = access;
        this.suppliers = suppliers;
        this.idempotency = idempotency;
    }

    record SupplierNameRequest(
            @Size(max = 60) String firstNames,
            @Size(max = 40) String paternalSurname,
            @Size(max = 40) String maternalSurname,
            @Size(max = 120) String legalName,
            @Size(max = 80) String tradeName) {}

    record SupplierRequest(
            SupplierKind kind,
            @NotNull @Valid SupplierNameRequest name,
            @Size(max = 20) String phone,
            DocumentKind documentType,
            @Size(max = 20) String documentNumber,
            Integer creditDays,
            @Size(max = 200) String note) {

        SupplierDraft toDraft() {
            return new SupplierDraft(
                    kind, new SupplierName(name.firstNames(), name.paternalSurname(), name.maternalSurname(), name.legalName(), name.tradeName()), phone,
                    documentType, documentNumber, creditDays, note);
        }
    }

    record SupplierUpdateRequest(@Positive int version, @NotNull @Valid SupplierRequest supplier) {}

    record CreatedSupplier(UUID id) {}

    @GetMapping("/suppliers")
    List<SupplierSummary> search(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestParam(required = false) @Size(max = 80) String search) {
        return suppliers.search(access.enter(person, businessId), search);
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedSupplier create(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody SupplierRequest request) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "supplier.create", request, CreatedSupplier.class,
                () -> new CreatedSupplier(suppliers.create(context, request.toDraft())));
    }

    @GetMapping("/suppliers/{supplierId}")
    SupplierDetail detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID supplierId) {
        return suppliers.detail(access.enter(person, businessId), supplierId);
    }

    @PutMapping("/suppliers/{supplierId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID supplierId,
            @Valid @RequestBody SupplierUpdateRequest request) {
        suppliers.update(access.enter(person, businessId), supplierId, request.version(), request.supplier().toDraft());
    }
}
