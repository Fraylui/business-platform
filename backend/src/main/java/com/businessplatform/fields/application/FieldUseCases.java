package com.businessplatform.fields.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.fields.application.port.FieldStore;
import com.businessplatform.fields.domain.FieldModels.Entity;
import com.businessplatform.fields.domain.FieldModels.FieldDraft;
import com.businessplatform.fields.domain.FieldModels.FieldView;
import com.businessplatform.fields.domain.FieldModels.RecordFields;
import com.businessplatform.fields.domain.FieldRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The fields a business adds to its products and customers, and the values each record keeps in them. */
@Service
public class FieldUseCases {

    private final FieldStore store;

    public FieldUseCases(FieldStore store) {
        this.store = store;
    }

    public List<FieldView> fields(AccessContext context, Entity entity) {
        return store.fields(context.businessId(), entity, canConfigure(context));
    }

    public List<FieldView> add(AccessContext context, Entity entity, FieldDraft draft) {
        requireConfigure(context);
        var clean = FieldRules.validated(draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (store.activeCount(businessId, entity) >= FieldRules.MAX_FIELDS) {
                throw new DomainException(Kind.CONFLICT, "TOO_MANY_FIELDS", "Ya tienes %d datos propios aquí. Archiva uno que no uses.".formatted(FieldRules.MAX_FIELDS));
            }
            if (!store.insert(businessId, entity, clean)) {
                throw nameTaken();
            }
            return store.fields(businessId, entity, true);
        });
    }

    public List<FieldView> change(AccessContext context, Entity entity, UUID fieldId, FieldDraft draft) {
        requireConfigure(context);
        var clean = FieldRules.validated(draft);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var current = store.fields(businessId, entity, true).stream().filter(field -> field.id().equals(fieldId)).findFirst().orElseThrow(DomainException::notFound);
            // Changing the type would leave saved values that no longer fit it.
            if (current.type() != clean.type()) {
                throw new DomainException(Kind.CONFLICT, "FIELD_TYPE_FIXED", "El tipo de un dato no se cambia. Crea uno nuevo y archiva este.");
            }
            if (!store.update(businessId, fieldId, clean)) {
                throw nameTaken();
            }
            return store.fields(businessId, entity, true);
        });
    }

    public List<FieldView> archive(AccessContext context, Entity entity, UUID fieldId, boolean archived) {
        requireConfigure(context);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            store.fields(businessId, entity, true).stream().filter(field -> field.id().equals(fieldId)).findFirst().orElseThrow(DomainException::notFound);
            if (!archived && store.activeCount(businessId, entity) >= FieldRules.MAX_FIELDS) {
                throw new DomainException(Kind.CONFLICT, "TOO_MANY_FIELDS", "Ya tienes %d datos propios aquí.".formatted(FieldRules.MAX_FIELDS));
            }
            if (!store.archive(businessId, fieldId, archived)) {
                throw nameTaken();
            }
            return store.fields(businessId, entity, true);
        });
    }

    public RecordFields values(AccessContext context, Entity entity, UUID recordId) {
        var businessId = context.businessId();
        if (!store.recordExists(businessId, entity, recordId)) {
            throw DomainException.notFound();
        }
        var fields = store.fields(businessId, entity, false);
        var active = fields.stream().map(FieldView::id).toList();
        var values = new HashMap<>(store.values(businessId, recordId));
        values.keySet().retainAll(active);
        return new RecordFields(fields, values);
    }

    public RecordFields save(AccessContext context, Entity entity, UUID recordId, Map<UUID, String> given) {
        if (!context.owner() && !context.has(entity == Entity.PRODUCT ? Permission.PRODUCT_MANAGE : Permission.SALES_SELL)) {
            throw DomainException.forbidden();
        }
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            if (!store.recordExists(businessId, entity, recordId)) {
                throw DomainException.notFound();
            }
            var fields = store.fields(businessId, entity, false);
            var clean = FieldRules.validatedValues(fields, given);
            var after = new HashMap<>(store.values(businessId, recordId));
            after.putAll(clean);
            var missing = FieldRules.missingRequired(fields, after);
            if (!missing.isEmpty()) {
                throw new DomainException(Kind.UNPROCESSABLE, "CUSTOM_FIELD_REQUIRED", "Completa: %s.".formatted(String.join(", ", missing)));
            }
            store.saveValues(businessId, recordId, clean);
            return values(context, entity, recordId);
        });
    }

    private static boolean canConfigure(AccessContext context) {
        return context.owner() || context.has(Permission.BUSINESS_CONFIGURE);
    }

    private static void requireConfigure(AccessContext context) {
        if (!canConfigure(context)) {
            throw DomainException.forbidden();
        }
    }

    private static DomainException nameTaken() {
        return new DomainException(Kind.CONFLICT, "FIELD_NAME_TAKEN", "Ya hay un dato con ese nombre.");
    }
}
