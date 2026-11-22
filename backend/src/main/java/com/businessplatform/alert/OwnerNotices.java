package com.businessplatform.alert;

import java.util.UUID;

/** Sends a short message to the phones of a business's owners, for things they asked to hear about. */
public interface OwnerNotices {

    void tellOwners(UUID businessId, String title, String body, String url);
}
