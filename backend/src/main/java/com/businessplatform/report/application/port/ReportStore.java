package com.businessplatform.report.application.port;

import com.businessplatform.report.domain.ReportModels.ReportIdleProduct;
import com.businessplatform.report.domain.ReportModels.ReportLossPerson;
import com.businessplatform.report.domain.ReportModels.ReportLossProduct;
import com.businessplatform.report.domain.ReportModels.ReportLossReason;
import com.businessplatform.report.domain.ReportModels.ReportMethodAmount;
import com.businessplatform.report.domain.ReportModels.ReportPersonAmount;
import com.businessplatform.report.domain.ReportModels.ReportProductAmount;
import com.businessplatform.report.domain.ReportModels.ReportSaleRow;
import com.businessplatform.report.domain.ReportModels.ReportWaiter;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only questions over the sales of one branch between two instants. A null {@code soldBy} means every seller. */
public interface ReportStore {

    boolean branchExists(UUID businessId, UUID branchId);

    /** {@code wholesaleCents} is what lines below their normal price brought in; {@code wholesaleGivenUpCents}, what they left on the table. */
    record Totals(long count, long totalCents, long returnsCents, long grossProfitCents, long wholesaleCents, long wholesaleGivenUpCents) {}

    Totals totals(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy);

    List<ReportMethodAmount> byMethod(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy);

    record Sold(Instant soldAt, long totalCents) {}

    List<Sold> sales(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy);

    List<ReportProductAmount> topProducts(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy, int limit);

    List<ReportPersonAmount> people(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy);

    List<ReportIdleProduct> idleProducts(UUID businessId, UUID branchId, Instant since);

    List<ReportSaleRow> saleRows(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy);

    List<ReportLossReason> lossReasons(UUID businessId, UUID branchId, Instant from, Instant to);

    List<ReportLossProduct> lossProducts(UUID businessId, UUID branchId, Instant from, Instant to, int limit);

    List<ReportLossPerson> lossPeople(UUID businessId, UUID branchId, Instant from, Instant to);

    /** Dishes charged in the period by the waiter who served them; {@code waiterId} limits it to one person. */
    List<ReportWaiter> waiters(UUID businessId, UUID branchId, Instant from, Instant to, UUID waiterId);
}
