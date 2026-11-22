package com.businessplatform.fields.application.port;

import com.businessplatform.fields.domain.FieldModels.Entity;
import com.businessplatform.fields.domain.FieldModels.FieldDraft;
import com.businessplatform.fields.domain.FieldModels.FieldView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

public interface FieldStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    List<FieldView> fields(UUID businessId, Entity entity, boolean withArchived);

    int activeCount(UUID businessId, Entity entity);

    /** Adds the field; false when another active field of the same kind already has that name. */
    boolean insert(UUID businessId, Entity entity, FieldDraft field);

    boolean update(UUID businessId, UUID fieldId, FieldDraft field);

    boolean archive(UUID businessId, UUID fieldId, boolean archived);

    boolean recordExists(UUID businessId, Entity entity, UUID recordId);

    Map<UUID, String> values(UUID businessId, UUID recordId);

    /** Saves each value; an empty one removes the field's value from the record. */
    void saveValues(UUID businessId, UUID recordId, Map<UUID, String> values);
}
