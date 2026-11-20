package com.businessplatform.category.application;

import com.businessplatform.category.BusinessCategories;
import com.businessplatform.category.application.port.AppearanceStore;
import com.businessplatform.category.application.port.CapabilityStore;
import com.businessplatform.category.application.port.CategorySource;
import com.businessplatform.category.domain.BrandAccent;
import com.businessplatform.category.domain.BusinessCapability;
import com.businessplatform.category.domain.BusinessCategory;
import com.businessplatform.category.domain.CategoryCatalog;
import com.businessplatform.team.AccessContext;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class CategoryUseCases implements BusinessCategories {

    private final CategoryCatalog catalog;
    private final CapabilityStore store;
    private final AppearanceStore appearance;

    /** A wrong category file stops the application at startup instead of failing for a customer. */
    public CategoryUseCases(CategorySource source, CapabilityStore store, AppearanceStore appearance) {
        this.catalog = new CategoryCatalog(source.load());
        this.store = store;
        this.appearance = appearance;
    }

    public List<BusinessCategory> categories() {
        return catalog.all();
    }

    @Override
    public void requireSelectable(List<String> categoryCodes) {
        catalog.capabilitiesOf(categoryCodes);
    }

    @Override
    public void applyStartingCapabilities(UUID businessId, UUID ownerId, List<String> categoryCodes) {
        store.replace(businessId, ownerId, catalog.capabilitiesOf(categoryCodes), "business.capabilities_started");
    }

    public Set<BusinessCapability> capabilities(AccessContext context) {
        return store.enabled(context.businessId());
    }

    /** Any business can use any ability, whatever category it registered with. */
    public void changeCapabilities(AccessContext context, Set<BusinessCapability> capabilities) {
        store.replace(context.businessId(), context.personId(), capabilities, "business.capabilities_changed");
    }

    public BrandAccent accent(AccessContext context) {
        return appearance.accent(context.businessId());
    }

    public void changeAccent(AccessContext context, BrandAccent accent) {
        appearance.changeAccent(context.businessId(), context.personId(), accent);
    }
}
