package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.QuoteModels.QuoteBuyer;
import com.businessplatform.sales.domain.QuoteModels.QuoteDetail;
import com.businessplatform.sales.domain.QuoteModels.QuoteLineView;
import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import com.businessplatform.sales.domain.QuoteModels.QuoteSummary;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Quotes, inside each business's own database. */
public interface QuoteStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    long nextNumber(UUID businessId);

    /** How many days a new quote keeps its prices. */
    int validDays(UUID businessId);

    record NewQuote(
            UUID id, long number, UUID branchId, UUID customerId, QuoteBuyer buyer, LocalDate validUntil, long totalCents, UUID createdBy, List<QuoteLineView> lines) {}

    void insert(UUID businessId, NewQuote quote);

    /** {@code today} decides whether an open quote shows as expired. */
    Optional<QuoteDetail> find(UUID businessId, UUID quoteId, LocalDate today);

    /** The same as {@link #find}, holding the quote until the transaction ends so two sales never take it at once. */
    Optional<QuoteDetail> lock(UUID businessId, UUID quoteId, LocalDate today);

    /** Newest first. {@code text} matches the number or the customer's name; {@code status} null means any. */
    List<QuoteSummary> search(UUID businessId, QuoteStatus status, String text, LocalDate today, int limit);

    /** False when the quote was no longer open. */
    boolean markVoided(UUID businessId, UUID quoteId);

    /** False when the quote was no longer open. */
    boolean markConverted(UUID businessId, UUID quoteId, UUID saleId);
}
