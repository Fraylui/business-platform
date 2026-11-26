package com.businessplatform.sales.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.adapter.in.SalesController.SaleLineRequest;
import com.businessplatform.sales.application.QuoteUseCases;
import com.businessplatform.sales.domain.QuoteModels.QuoteBuyer;
import com.businessplatform.sales.domain.QuoteModels.QuoteDetail;
import com.businessplatform.sales.domain.QuoteModels.QuoteRequest;
import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import com.businessplatform.sales.domain.QuoteModels.QuoteSummary;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Price offers that are not receipts and turn into a sale at the counter. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class QuoteController {

    private final BusinessAccess access;
    private final QuoteUseCases quotes;

    QuoteController(BusinessAccess access, QuoteUseCases quotes) {
        this.access = access;
        this.quotes = quotes;
    }

    /** Only what is needed to reach the buyer: a name and a mobile, both optional. */
    record QuoteBuyerRequest(
            @Size(max = 100) String firstNames,
            @Size(max = 100) String paternalSurname,
            @Size(max = 100) String maternalSurname,
            @Pattern(regexp = "[0-9 +]{0,20}") String phone) {}

    /** For a customer of the list or a buyer typed at the counter, never both. */
    record NewQuoteRequest(
            @NotNull UUID branchId,
            UUID customerId,
            @Valid QuoteBuyerRequest buyer,
            @NotEmpty @Size(max = 200) List<@Valid SaleLineRequest> lines) {

        QuoteRequest toQuote() {
            return new QuoteRequest(
                    branchId, customerId,
                    buyer == null ? null : new QuoteBuyer(buyer.firstNames(), buyer.paternalSurname(), buyer.maternalSurname(), buyer.phone()),
                    lines.stream().map(SaleLineRequest::toLine).toList());
        }
    }

    @PostMapping("/quotes")
    @ResponseStatus(HttpStatus.CREATED)
    QuoteDetail create(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody NewQuoteRequest request) {
        return quotes.create(access.enter(person, businessId), request.toQuote());
    }

    @GetMapping("/quotes")
    List<QuoteSummary> search(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestParam(required = false) QuoteStatus status,
            @RequestParam(required = false) String q) {
        return quotes.search(access.enter(person, businessId), status, q);
    }

    @GetMapping("/quotes/{quoteId}")
    QuoteDetail detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID quoteId) {
        return quotes.detail(access.enter(person, businessId), quoteId);
    }

    @PostMapping("/quotes/{quoteId}/void")
    QuoteDetail voidQuote(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID quoteId) {
        return quotes.voidQuote(access.enter(person, businessId), quoteId);
    }

    @PostMapping("/quotes/{quoteId}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    QuoteDetail duplicate(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID quoteId) {
        return quotes.duplicate(access.enter(person, businessId), quoteId);
    }
}
