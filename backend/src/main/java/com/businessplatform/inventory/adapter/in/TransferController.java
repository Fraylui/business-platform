package com.businessplatform.inventory.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.inventory.application.TransferUseCases;
import com.businessplatform.inventory.domain.TransferModels.ReceivedLine;
import com.businessplatform.inventory.domain.TransferModels.TransferLineRequest;
import com.businessplatform.inventory.domain.TransferModels.TransferRequest;
import com.businessplatform.inventory.domain.TransferModels.TransferRow;
import com.businessplatform.inventory.domain.TransferModels.TransferStatus;
import com.businessplatform.inventory.domain.TransferModels.TransferView;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Goods sent from one branch and received in another. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class TransferController {

    private final BusinessAccess access;
    private final TransferUseCases transfers;
    private final IdempotencyGuard idempotency;

    TransferController(BusinessAccess access, TransferUseCases transfers, IdempotencyGuard idempotency) {
        this.access = access;
        this.transfers = transfers;
        this.idempotency = idempotency;
    }

    record TransferLineBody(
            @NotNull UUID productId,
            UUID variantId,
            @NotNull UUID presentationId,
            @Positive @Max(1_000_000_000L) long quantity,
            @Size(max = 200) List<@NotBlank @Size(max = 60) String> serials) {}

    /** {@code receiveNow} sends and receives in one step. */
    record TransferBody(
            @NotNull UUID fromBranchId,
            @NotNull UUID toBranchId,
            @Size(max = 200) String note,
            boolean receiveNow,
            @NotEmpty @Size(max = 200) List<@Valid @NotNull TransferLineBody> lines) {

        TransferRequest toRequest() {
            return new TransferRequest(fromBranchId, toBranchId, note,
                    lines.stream().map(line -> new TransferLineRequest(line.productId(), line.variantId(), line.presentationId(), line.quantity(), line.serials())).toList(),
                    receiveNow);
        }
    }

    record ReceivedLineBody(@NotNull UUID lineId, @PositiveOrZero long quantity, @Size(max = 200) List<@NotBlank @Size(max = 60) String> serials,
                            @Size(max = 120) String reason) {}

    record ReceiveBody(@NotEmpty @Size(max = 200) List<@Valid @NotNull ReceivedLineBody> lines) {}

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    TransferView send(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody TransferBody body) {
        if (key == null) {
            throw new DomainException(DomainException.Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "La solicitud no se pudo identificar.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "inventory.send-transfer", body, TransferView.class,
                () -> transfers.send(context, body.toRequest()));
    }

    @GetMapping("/transfers")
    List<TransferRow> list(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestParam(required = false) TransferStatus status,
            @RequestParam(required = false) UUID branchId) {
        return transfers.list(access.enter(person, businessId), status, branchId);
    }

    @GetMapping("/transfers/{transferId}")
    TransferView detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID transferId) {
        return transfers.detail(access.enter(person, businessId), transferId);
    }

    @PostMapping("/transfers/{transferId}/receive")
    TransferView receive(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID transferId, @Valid @RequestBody ReceiveBody body) {
        return transfers.receive(access.enter(person, businessId), transferId,
                body.lines().stream().map(line -> new ReceivedLine(line.lineId(), line.quantity(), line.serials(), line.reason())).toList());
    }

    @PostMapping("/transfers/{transferId}/cancel")
    TransferView cancel(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID transferId) {
        return transfers.cancel(access.enter(person, businessId), transferId);
    }
}
