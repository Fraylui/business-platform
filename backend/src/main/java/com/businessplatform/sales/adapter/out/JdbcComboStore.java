package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.ComboStore;
import com.businessplatform.sales.domain.ComboModels.ComboGroup;
import com.businessplatform.sales.domain.ComboModels.ComboGroupRequest;
import com.businessplatform.sales.domain.ComboModels.ComboOption;
import com.businessplatform.tenancy.TenancyService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcComboStore implements ComboStore {

    private final TenancyService tenancy;

    JdbcComboStore(TenancyService tenancy) {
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
    public boolean combosEnabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'COMBOS')", Boolean.class));
    }

    @Override
    public Optional<ComboProduct> product(UUID businessId, UUID productId) {
        return jdbc(businessId).query(
                "SELECT id, name, kind = 'SERVICE' AS service, status = 'ACTIVE' AS active FROM product WHERE id = ?",
                (row, index) -> new ComboProduct(row.getObject("id", UUID.class), row.getString("name"), row.getBoolean("service"), row.getBoolean("active")),
                productId).stream().findFirst();
    }

    @Override
    public void lockProduct(UUID businessId, UUID productId) {
        jdbc(businessId).query("SELECT id FROM product WHERE id = ? FOR UPDATE", (row, index) -> row.getObject(1), productId);
    }

    @Override
    public boolean usedAsOption(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM combo_option WHERE product_id = ?)", Boolean.class, productId));
    }

    @Override
    public List<ComboGroup> groups(UUID businessId, UUID comboId) {
        var groups = new LinkedHashMap<UUID, ComboGroup>();
        jdbc(businessId).query(
                """
                SELECT g.id, g.name, g.required, o.product_id, p.name AS option_name
                FROM combo_group g
                LEFT JOIN combo_option o ON o.group_id = g.id
                LEFT JOIN product p ON p.id = o.product_id
                WHERE g.product_id = ?
                ORDER BY g.position, o.position
                """,
                row -> {
                    var id = row.getObject("id", UUID.class);
                    var group = groups.computeIfAbsent(id, key -> {
                        try {
                            return new ComboGroup(id, row.getString("name"), row.getBoolean("required"), new ArrayList<>());
                        } catch (java.sql.SQLException exception) {
                            throw new IllegalStateException(exception);
                        }
                    });
                    var option = row.getObject("product_id", UUID.class);
                    if (option != null) {
                        group.options().add(new ComboOption(option, row.getString("option_name")));
                    }
                },
                comboId);
        return groups.values().stream().map(group -> new ComboGroup(group.id(), group.name(), group.required(), List.copyOf(group.options()))).toList();
    }

    @Override
    public void replace(UUID businessId, UUID comboId, List<ComboGroupRequest> groups) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM combo_group WHERE product_id = ?", comboId);
        for (var position = 0; position < groups.size(); position++) {
            var group = groups.get(position);
            var groupId = jdbc.queryForObject("INSERT INTO combo_group (product_id, name, position, required) VALUES (?, ?, ?, ?) RETURNING id",
                    UUID.class, comboId, group.name(), position, !Boolean.FALSE.equals(group.required()));
            for (var option = 0; option < group.optionIds().size(); option++) {
                jdbc.update("INSERT INTO combo_option (group_id, product_id, position) VALUES (?, ?, ?)", groupId, group.optionIds().get(option), option);
            }
        }
    }
}
