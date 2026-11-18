package com.businessplatform.category;

import java.util.List;
import java.util.UUID;

/** What other modules may ask about business categories. */
public interface BusinessCategories {

    /** Rejects a code that is not in the published list. */
    void requireSelectable(List<String> categoryCodes);

    /** Turns on what the chosen categories usually need. The business can change it afterwards. */
    void applyStartingCapabilities(UUID businessId, UUID ownerId, List<String> categoryCodes);
}
