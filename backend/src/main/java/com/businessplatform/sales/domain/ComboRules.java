package com.businessplatform.sales.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.domain.ComboModels.ComboGroup;
import com.businessplatform.sales.domain.ComboModels.ComboGroupRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class ComboRules {

    public static final int MAX_GROUPS = 6;
    public static final int MAX_OPTIONS = 12;
    public static final int MAX_GROUP_NAME = 40;

    private ComboRules() {}

    /** Up to 6 groups with different names, each with 1 to 12 different options. An empty list removes the menu's groups. */
    public static List<ComboGroupRequest> check(UUID comboId, List<ComboGroupRequest> groups) {
        if (groups == null) {
            throw invalid("COMBO_REQUIRED", "Indica los grupos del menú.");
        }
        if (groups.size() > MAX_GROUPS) {
            throw invalid("TOO_MANY_GROUPS", "Un menú puede tener hasta %d grupos.".formatted(MAX_GROUPS));
        }
        var names = new HashSet<String>();
        var clean = new ArrayList<ComboGroupRequest>();
        for (var group : groups) {
            var name = group == null || group.name() == null ? "" : group.name().strip();
            if (name.isEmpty() || name.length() > MAX_GROUP_NAME) {
                throw invalid("GROUP_NAME_INVALID", "Cada grupo necesita un nombre de hasta %d letras, como Entrada o Segundo.".formatted(MAX_GROUP_NAME));
            }
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw invalid("GROUP_NAME_REPEATED", "Ya hay un grupo llamado %s.".formatted(name));
            }
            var options = group.optionIds() == null ? List.<UUID>of() : group.optionIds();
            if (options.isEmpty() || options.size() > MAX_OPTIONS) {
                throw invalid("GROUP_OPTIONS_INVALID", "Cada grupo lleva de 1 a %d opciones.".formatted(MAX_OPTIONS));
            }
            if (options.contains(null) || options.contains(comboId) || new HashSet<>(options).size() != options.size()) {
                throw invalid("GROUP_OPTIONS_INVALID", "Elige opciones distintas, y que no sean el mismo menú.");
            }
            clean.add(new ComboGroupRequest(name, !Boolean.FALSE.equals(group.required()), List.copyOf(options)));
        }
        return clean;
    }

    /**
     * The options a customer chose, one per group at most and one in every required group, in the menu's group order.
     */
    public static List<UUID> choices(String comboName, List<ComboGroup> groups, List<UUID> chosen) {
        var wanted = chosen == null ? List.<UUID>of() : chosen;
        var picked = new ArrayList<UUID>();
        for (var group : groups) {
            var inGroup = group.options().stream().map(option -> option.productId()).filter(wanted::contains).toList();
            if (inGroup.size() > 1) {
                throw invalid("ONE_CHOICE_PER_GROUP", "Elige una sola opción de %s.".formatted(group.name()));
            }
            if (inGroup.isEmpty() && group.required()) {
                throw invalid("COMBO_CHOICE_MISSING", "Elige %s para %s.".formatted(group.name().toLowerCase(Locale.ROOT), comboName));
            }
            picked.addAll(inGroup);
        }
        if (picked.size() != new HashSet<>(wanted).size()) {
            throw invalid("CHOICE_NOT_IN_COMBO", "Una de las opciones no es parte de %s.".formatted(comboName));
        }
        return picked;
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.INVALID, code, message);
    }
}
