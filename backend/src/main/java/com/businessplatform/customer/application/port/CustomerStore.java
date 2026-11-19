package com.businessplatform.customer.application.port;

import com.businessplatform.customer.domain.CustomerModels.CustomerDetail;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerSummary;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface CustomerStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /** Empty when another customer already has that document. */
    Optional<UUID> insert(UUID businessId, CustomerDraft draft, UUID createdBy);

    /** False when another customer already has that document. */
    boolean update(UUID businessId, UUID customerId, CustomerDraft draft);

    /** Holds the customer until the transaction ends, so two changes or two credits never cross. */
    boolean lock(UUID businessId, UUID customerId);

    Optional<CustomerDetail> find(UUID businessId, UUID customerId);

    /** Every word must appear in a name, the phone or the document, without accents or capital letters. */
    List<CustomerSummary> search(UUID businessId, String text, int limit);

    void recordEvent(UUID businessId, UUID actorId, String action, UUID customerId);
}
