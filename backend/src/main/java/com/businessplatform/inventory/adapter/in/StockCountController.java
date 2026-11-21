package com.businessplatform.inventory.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.inventory.application.StockCountUseCases;
import com.businessplatform.inventory.domain.StockCountModels.CountConfirmed;
import com.businessplatform.inventory.domain.StockCountModels.CountPending;
import com.businessplatform.inventory.domain.StockCountModels.StockCount;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

/** Guided counts of a branch's shelves. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class StockCountController {

    private final BusinessAccess access;
    private final StockCountUseCases counts;
    private final IdempotencyGuard idempotency;

    StockCountController(BusinessAccess access, StockCountUseCases counts, IdempotencyGuard idempotency) {
        this.access = access;
        this.counts = counts;
        this.idempotency = idempotency;
    }

    record NewCountRequest(@NotNull UUID branchId, @Size(max = 80) String name) {}

    record CountedRequest(@NotNull UUID productId, UUID variantId, @NotNull @PositiveOrZero @Max(StockCountUseCases.MOST_COUNTED) Long quantity) {}

    /** What the manager reviewed before confirming. */
    record ConfirmRequest(@PositiveOrZero int reviewedLines, Instant reviewedUntil) {}

    /** What makes two confirmations the same: the count and what was reviewed. */
    private record ConfirmFingerprint(UUID countId, ConfirmRequest reviewed) {}

    @PostMapping("/stock-counts")
    @ResponseStatus(HttpStatus.CREATED)
    StockCount start(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody NewCountRequest request) {
        return counts.start(access.enter(person, businessId), request.branchId(), request.name());
    }

    /** The count open at a branch; no content when there is none. */
    @GetMapping("/branches/{branchId}/stock-counts/open")
    ResponseEntity<StockCount> current(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return counts.current(access.enter(person, businessId), branchId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/stock-counts/{countId}")
    StockCount get(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID countId) {
        return counts.get(access.enter(person, businessId), countId);
    }

    @GetMapping("/stock-counts/{countId}/pending")
    List<CountPending> pending(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID countId, @RequestParam(defaultValue = "") String q) {
        return counts.pending(access.enter(person, businessId), countId, q.length() > 80 ? q.substring(0, 80) : q);
    }

    /** Counting the same item again replaces the earlier count, so a retry is harmless. */
    @PutMapping("/stock-counts/{countId}/lines")
    StockCount count(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID countId, @Valid @RequestBody CountedRequest request) {
        return counts.count(access.enter(person, businessId), countId, request.productId(), request.variantId(), request.quantity());
    }

    @PostMapping("/stock-counts/{countId}/confirmation")
    CountConfirmed confirm(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID countId,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody(required = false) ConfirmRequest request) {
        if (key == null) {
            throw new DomainException(Kind.INVALID, "IDEMPOTENCY_KEY_REQUIRED", "Falta la clave de la operación.");
        }
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "inventory.confirm-count", new ConfirmFingerprint(countId, request), CountConfirmed.class,
                () -> request == null ? counts.confirm(context, countId) : counts.confirm(context, countId, request.reviewedLines(), request.reviewedUntil()));
    }

    @PostMapping("/stock-counts/{countId}/cancellation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID countId) {
        counts.cancel(access.enter(person, businessId), countId);
    }
}
