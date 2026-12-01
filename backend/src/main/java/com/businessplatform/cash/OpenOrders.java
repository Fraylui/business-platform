package com.businessplatform.cash;

import java.util.UUID;

/**
 * Orders still open in a branch, asked before closing its register. Another module answers it: the cash module does
 * not know about tables.
 */
public interface OpenOrders {

    /** True when the business chose not to close a register while the branch has orders left to charge. */
    boolean blockClosing(UUID businessId, UUID branchId);
}
