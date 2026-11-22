package com.businessplatform.automation.application.port;

import java.util.UUID;

/** Tells the owners on their phones. It must only send once the change that caused it is saved. */
public interface RuleNotifier {

    void tellOwnersAfterCommit(UUID businessId, String title, String body);
}
