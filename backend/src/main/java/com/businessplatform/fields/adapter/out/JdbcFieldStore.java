package com.businessplatform.fields.adapter.out;

import com.businessplatform.fields.application.port.FieldStore;
import com.businessplatform.fields.domain.FieldModels.Entity;
import com.businessplatform.fields.domain.FieldModels.FieldDraft;
import com.businessplatform.fields.domain.FieldModels.FieldType;
import com.businessplatform.fields.domain.FieldModels.FieldView;
import com.businessplatform.tenancy.TenancyService;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcFieldStore implements FieldStore {

    private final TenancyService tenancy;

    JdbcFieldStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public List<FieldView> fields(UUID businessId, Entity entity, boolean withArchived) {
        return jdbc(businessId).query(
                "SELECT id, entity, label, type, options, required, position, archived FROM custom_field WHERE entity = ? AND (? OR NOT archived) ORDER BY archived, position, created_at",
                (row, index) -> new FieldView(
                        row.getObject("id", UUID.class),
                        Entity.valueOf(row.getString("entity")),
                        row.getString("label"),
                        FieldType.valueOf(row.getString("type")),
                        Arrays.asList((String[]) row.getArray("options").getArray()),
                        row.getBoolean("required"),
                        row.getInt("position"),
                        row.getBoolean("archived")),
                entity.name(), withArchived);
    }

    @Override
    public int activeCount(UUID businessId, Entity entity) {
        var total = jdbc(businessId).queryForObject("SELECT count(*) FROM custom_field WHERE entity = ? AND NOT archived", Integer.class, entity.name());
        return total == null ? 0 : total;
    }

    @Override
    public boolean insert(UUID businessId, Entity entity, FieldDraft field) {
        try {
            jdbc(businessId).update(
                    """
                    INSERT INTO custom_field (entity, label, type, options, required, position)
                    VALUES (?, ?, ?, ?, ?, (SELECT COALESCE(max(position), 0) + 1 FROM custom_field WHERE entity = ?))
                    """,
                    entity.name(), field.label(), field.type().name(), field.options().toArray(String[]::new), field.required(), entity.name());
            return true;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    @Override
    public boolean update(UUID businessId, UUID fieldId, FieldDraft field) {
        try {
            return jdbc(businessId).update(
                    "UPDATE custom_field SET label = ?, type = ?, options = ?, required = ? WHERE id = ?",
                    field.label(), field.type().name(), field.options().toArray(String[]::new), field.required(), fieldId) == 1;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    @Override
    public boolean archive(UUID businessId, UUID fieldId, boolean archived) {
        try {
            return jdbc(businessId).update("UPDATE custom_field SET archived = ? WHERE id = ?", archived, fieldId) == 1;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    @Override
    public boolean recordExists(UUID businessId, Entity entity, UUID recordId) {
        var sql = entity == Entity.PRODUCT ? "SELECT EXISTS (SELECT 1 FROM product WHERE id = ?)" : "SELECT EXISTS (SELECT 1 FROM customer WHERE id = ?)";
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(sql, Boolean.class, recordId));
    }

    @Override
    public Map<UUID, String> values(UUID businessId, UUID recordId) {
        var values = new LinkedHashMap<UUID, String>();
        jdbc(businessId).query(
                "SELECT field_id, value FROM custom_value WHERE entity_id = ?",
                row -> {
                    values.put(row.getObject("field_id", UUID.class), row.getString("value"));
                },
                recordId);
        return values;
    }

    @Override
    public void saveValues(UUID businessId, UUID recordId, Map<UUID, String> values) {
        var jdbc = jdbc(businessId);
        values.forEach((fieldId, value) -> {
            if (value.isEmpty()) {
                jdbc.update("DELETE FROM custom_value WHERE field_id = ? AND entity_id = ?", fieldId, recordId);
            } else {
                jdbc.update(
                        "INSERT INTO custom_value (field_id, entity_id, value) VALUES (?, ?, ?) ON CONFLICT (field_id, entity_id) DO UPDATE SET value = EXCLUDED.value",
                        fieldId, recordId, value);
            }
        });
    }
}
