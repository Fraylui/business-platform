package com.businessplatform.fields.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.fields.application.FieldUseCases;
import com.businessplatform.fields.domain.FieldModels.Entity;
import com.businessplatform.fields.domain.FieldModels.FieldDraft;
import com.businessplatform.fields.domain.FieldModels.FieldType;
import com.businessplatform.fields.domain.FieldModels.FieldView;
import com.businessplatform.fields.domain.FieldModels.RecordFields;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
class FieldController {

    private final BusinessAccess access;
    private final FieldUseCases fields;

    FieldController(BusinessAccess access, FieldUseCases fields) {
        this.access = access;
        this.fields = fields;
    }

    record FieldRequest(@NotBlank @Size(max = 40) String label, @NotNull FieldType type, @Size(max = 30) List<String> options, boolean required) {

        FieldDraft toDraft() {
            return new FieldDraft(label, type, options == null ? List.of() : options, required);
        }
    }

    record ArchiveRequest(boolean archived) {}

    /** The kind of record in the path: "products" or "customers". */
    private static Entity entity(String segment) {
        return switch (segment) {
            case "products" -> Entity.PRODUCT;
            case "customers" -> Entity.CUSTOMER;
            default -> throw DomainException.notFound();
        };
    }

    record ValuesRequest(@NotNull @Size(max = 20) Map<UUID, String> values) {}

    @GetMapping("/custom-fields/{entity}")
    List<FieldView> list(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String entity) {
        return fields.fields(access.enter(person, businessId), entity(entity));
    }

    @PostMapping("/custom-fields/{entity}")
    @ResponseStatus(HttpStatus.CREATED)
    List<FieldView> add(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String entity, @Valid @RequestBody FieldRequest request) {
        return fields.add(access.enter(person, businessId), entity(entity), request.toDraft());
    }

    @PutMapping("/custom-fields/{entity}/{fieldId}")
    List<FieldView> change(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String entity, @PathVariable UUID fieldId,
            @Valid @RequestBody FieldRequest request) {
        return fields.change(access.enter(person, businessId), entity(entity), fieldId, request.toDraft());
    }

    @PutMapping("/custom-fields/{entity}/{fieldId}/archived")
    List<FieldView> archive(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String entity, @PathVariable UUID fieldId,
            @RequestBody ArchiveRequest request) {
        return fields.archive(access.enter(person, businessId), entity(entity), fieldId, request.archived());
    }

    @GetMapping("/custom-values/{entity}/{recordId}")
    RecordFields values(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String entity, @PathVariable UUID recordId) {
        return fields.values(access.enter(person, businessId), entity(entity), recordId);
    }

    @PutMapping("/custom-values/{entity}/{recordId}")
    RecordFields save(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable String entity, @PathVariable UUID recordId,
            @Valid @RequestBody ValuesRequest request) {
        return fields.save(access.enter(person, businessId), entity(entity), recordId, request.values());
    }
}
