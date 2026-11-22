package com.businessplatform.alert.application.port;

import com.businessplatform.alert.domain.AlertModels.AlertKind;
import com.businessplatform.alert.domain.AlertModels.AlertSettings;
import com.businessplatform.alert.domain.AlertModels.NrusCategory;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Read-only questions over the business's records, plus its alert settings and each person's silences. */
public interface AlertStore {

    boolean branchExists(UUID businessId, UUID branchId);

    /** The active people with the owner role, who hear what the business's rules say. */
    List<UUID> owners(UUID businessId);

    boolean usesWorkOrders(UUID businessId);

    AlertSettings settings(UUID businessId);

    void saveSettings(UUID businessId, AlertSettings settings);

    Set<AlertKind> muted(UUID businessId, UUID personId);

    void mute(UUID businessId, UUID personId, AlertKind kind, boolean muted);

    /** How many things match and the first few names, to say them in one line. */
    record Found(int count, List<String> names) {}

    Found lowStock(UUID businessId, UUID branchId);

    Found expiring(UUID businessId, UUID branchId, LocalDate until);

    Found overdueCredit(UUID businessId, Instant quietSince);

    Found walletPending(UUID businessId, UUID branchId);

    Found supplierDue(UUID businessId, UUID branchId, LocalDate until);

    Found layawayOverdue(UUID businessId, UUID branchId, LocalDate today);

    Found workOrderLate(UUID businessId, UUID branchId, LocalDate today);

    /** The larger of what was sold and what was bought in the month, across every branch. */
    long monthMovement(UUID businessId, Instant from, Instant to, LocalDate firstDay, LocalDate lastDay);

    record TaxCap(long monthlyCapCents, int warnPercent) {}

    TaxCap taxCap(UUID businessId, NrusCategory category);

    /** Every branch of the business, for whoever works in all of them. */
    List<UUID> branches(UUID businessId);

    /** The active businesses a person belongs to, with their trade name. */
    record Membership(UUID businessId, String tradeName) {}

    List<Membership> businessesOf(UUID personId);

    /** Records that this alert reached the person today; false when it already had. */
    boolean markDelivered(UUID businessId, UUID personId, String alertKey, LocalDate day);
}
