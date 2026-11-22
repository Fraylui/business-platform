package com.businessplatform.category.application;

import com.businessplatform.category.BusinessCategories;
import com.businessplatform.category.PaidExtra;
import com.businessplatform.category.PaidExtras;
import com.businessplatform.category.application.port.AppearanceStore;
import com.businessplatform.category.application.port.CapabilityStore;
import com.businessplatform.category.application.port.CategorySource;
import com.businessplatform.category.domain.BrandAccent;
import com.businessplatform.category.domain.BusinessCapability;
import com.businessplatform.category.domain.BusinessCategory;
import com.businessplatform.category.domain.CategoryCatalog;
import com.businessplatform.common.DomainException;
import com.businessplatform.team.AccessContext;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class CategoryUseCases implements BusinessCategories, PaidExtras {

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

    /**
     * Any business can use any free ability, whatever category it registered with. Paid extras keep whatever state
     * the platform gave them: asking for one that is not paid for is refused.
     */
    public void changeCapabilities(AccessContext context, Set<BusinessCapability> capabilities) {
        var current = store.enabled(context.businessId());
        var asked = EnumSet.noneOf(BusinessCapability.class);
        asked.addAll(capabilities);
        for (var capability : asked) {
            if (capability.paid() && !current.contains(capability)) {
                throw new DomainException(DomainException.Kind.FORBIDDEN, "PAID_EXTRA",
                        "Esta funci\u00f3n es un extra pagado. Act\u00edvala desde tu plan.");
            }
        }
        asked.removeIf(BusinessCapability::paid);
        current.stream().filter(BusinessCapability::paid).forEach(asked::add);
        store.replace(context.businessId(), context.personId(), asked, "business.capabilities_changed");
    }

    @Override
    public void grant(UUID businessId, PaidExtra extra, UUID actorId) {
        var next = EnumSet.noneOf(BusinessCapability.class);
        next.addAll(store.enabled(businessId));
        next.add(capabilityOf(extra));
        store.replace(businessId, actorId, next, "business.extra_granted");
    }

    @Override
    public Set<PaidExtra> granted(UUID businessId) {
        var enabled = store.enabled(businessId);
        var granted = EnumSet.noneOf(PaidExtra.class);
        for (var extra : PaidExtra.values()) {
            if (enabled.contains(capabilityOf(extra))) {
                granted.add(extra);
            }
        }
        return granted;
    }

    @Override
    public void revoke(UUID businessId, PaidExtra extra, UUID actorId) {
        var next = EnumSet.noneOf(BusinessCapability.class);
        next.addAll(store.enabled(businessId));
        next.remove(capabilityOf(extra));
        store.replace(businessId, actorId, next, "business.extra_revoked");
    }

    /** Each paid extra is an ability of the same name, marked paid. */
    private static BusinessCapability capabilityOf(PaidExtra extra) {
        return BusinessCapability.valueOf(extra.name());
    }

    public BrandAccent accent(AccessContext context) {
        return appearance.accent(context.businessId());
    }

    public void changeAccent(AccessContext context, BrandAccent accent) {
        appearance.changeAccent(context.businessId(), context.personId(), accent);
    }
}
