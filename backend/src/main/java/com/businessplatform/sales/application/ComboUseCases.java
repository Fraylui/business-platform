package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.application.port.ComboStore;
import com.businessplatform.sales.domain.ComboModels.ComboGroup;
import com.businessplatform.sales.domain.ComboModels.ComboRequest;
import com.businessplatform.sales.domain.ComboModels.ComboView;
import com.businessplatform.sales.domain.ComboRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Menus and combos. A menu is a service with a price; what it takes from stock are the options chosen, each a dish of
 * its own with its stock or its recipe.
 */
@Service
public class ComboUseCases {

    private final ComboStore store;

    public ComboUseCases(ComboStore store) {
        this.store = store;
    }

    public ComboView combo(AccessContext context, UUID productId) {
        requireEnabled(context);
        var businessId = context.businessId();
        store.product(businessId, productId).orElseThrow(DomainException::notFound);
        return new ComboView(productId, store.groups(businessId, productId));
    }

    public ComboView replace(AccessContext context, UUID productId, ComboRequest request) {
        requireEnabled(context);
        if (!context.has(Permission.PRODUCT_MANAGE)) {
            throw DomainException.forbidden();
        }
        var groups = ComboRules.check(productId, request == null ? null : request.groups());
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            store.lockProduct(businessId, productId);
            var combo = store.product(businessId, productId).orElseThrow(DomainException::notFound);
            if (!groups.isEmpty() && !combo.service()) {
                throw new DomainException(Kind.UNPROCESSABLE, "COMBO_MUST_BE_SERVICE",
                        "Crea el menú como servicio: lo que se descuenta del stock son las opciones que elige el cliente.");
            }
            if (!groups.isEmpty() && store.usedAsOption(businessId, productId)) {
                throw new DomainException(Kind.UNPROCESSABLE, "COMBO_NESTED", "%s es opción de otro menú.".formatted(combo.name()));
            }
            for (var option : groups.stream().flatMap(group -> group.optionIds().stream()).toList()) {
                var found = store.product(businessId, option).filter(ComboStore.ComboProduct::active)
                        .orElseThrow(() -> new DomainException(Kind.UNPROCESSABLE, "OPTION_NOT_FOUND", "Elige opciones que sigan a la venta."));
                if (!store.groups(businessId, found.id()).isEmpty()) {
                    throw new DomainException(Kind.UNPROCESSABLE, "COMBO_NESTED", "%s ya es un menú y no puede ser opción.".formatted(found.name()));
                }
            }
            store.replace(businessId, productId, groups);
            return null;
        });
        return combo(context, productId);
    }

    /** The menu's groups, or none when the product is not a menu or the business does not use menus. */
    List<ComboGroup> groupsOf(UUID businessId, UUID productId) {
        return store.combosEnabled(businessId) ? store.groups(businessId, productId) : List.of();
    }

    private void requireEnabled(AccessContext context) {
        if (!store.combosEnabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "COMBOS_NOT_ENABLED", "Este negocio no tiene activados los menús.");
        }
    }
}
