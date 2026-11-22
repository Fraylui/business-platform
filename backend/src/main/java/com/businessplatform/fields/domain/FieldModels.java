package com.businessplatform.fields.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FieldModels {

    private FieldModels() {
    }

    public enum Entity { PRODUCT, CUSTOMER }

    public enum FieldType { TEXT, NUMBER, DATE, CHOICE, YES_NO }

    public record FieldDraft(String label, FieldType type, List<String> options, boolean required) {}

    public record FieldView(UUID id, Entity entity, String label, FieldType type, List<String> options, boolean required, int position, boolean archived) {}

    /** The fields of one kind of record with the values one record has, keyed by field id. */
    public record RecordFields(List<FieldView> fields, Map<UUID, String> values) {}
}
