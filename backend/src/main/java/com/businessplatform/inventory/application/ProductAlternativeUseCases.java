package com.businessplatform.inventory.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.ProductAlternativeStore;
import com.businessplatform.inventory.application.port.ProductAlternativeStore.ChosenAlternative;
import com.businessplatform.team.AccessContext;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The owner decides what to offer when a product cannot be sold. */
@Service
public class ProductAlternativeUseCases {

    private static final int MAX_ALTERNATIVES = 5;

    private final ProductAlternativeStore store;

    public ProductAlternativeUseCases(ProductAlternativeStore store) {
        this.store = store;
    }

    public List<ChosenAlternative> alternativesOf(AccessContext context, UUID productId) {
        requireProduct(context.businessId(), productId);
        return store.alternativesOf(context.businessId(), productId);
    }

    public void replace(AccessContext context, UUID productId, List<UUID> requested) {
        var businessId = context.businessId();
        requireProduct(businessId, productId);
        var alternatives = requested.stream().distinct().toList();
        if (alternatives.size() > MAX_ALTERNATIVES) {
            throw invalid("Elige hasta %d alternativos.".formatted(MAX_ALTERNATIVES));
        }
        if (alternatives.contains(productId)) {
            throw invalid("Un producto no puede ser alternativo de sí mismo.");
        }
        if (!alternatives.isEmpty() && !store.allActive(businessId, alternatives)) {
            throw invalid("Elige productos que sigan a la venta.");
        }
        if (!alternatives.isEmpty() && store.anyControlled(businessId, alternatives)) {
            throw invalid("Un medicamento controlado no se puede ofrecer en lugar de otro producto.");
        }
        store.replace(businessId, productId, alternatives);
    }

    private void requireProduct(UUID businessId, UUID productId) {
        if (!store.allActive(businessId, List.of(productId))) {
            throw DomainException.notFound();
        }
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_ALTERNATIVES", message);
    }
}
