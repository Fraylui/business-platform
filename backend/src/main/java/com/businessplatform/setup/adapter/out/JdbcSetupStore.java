package com.businessplatform.setup.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.setup.application.port.SetupStore;
import com.businessplatform.setup.domain.SetupModels.SetupChange;
import com.businessplatform.setup.domain.SetupModels.SetupChoices;
import com.businessplatform.setup.domain.SetupModels.SetupFacts;
import com.businessplatform.tenancy.TenancyService;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** Reads the facts straight from the business's own tables; it never changes them. */
@Repository
class JdbcSetupStore implements SetupStore {

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcSetupStore(TenancyService tenancy, AuditLog audit) {
        this.tenancy = tenancy;
        this.audit = audit;
    }

    @Override
    public SetupFacts facts(UUID businessId) {
        return tenancy.open(businessId).jdbc().queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM stock_balance WHERE quantity > 0) AS stocked,
                       EXISTS (SELECT 1 FROM sale) AS sold,
                       EXISTS (SELECT 1 FROM branch_cash_setting WHERE mode <> 'INCOME_ONLY') AS cash_changed,
                       (SELECT count(*) FROM staff_member WHERE status = 'active') > 1 AS team
                """,
                (row, index) -> new SetupFacts(row.getBoolean("stocked"), row.getBoolean("sold"), row.getBoolean("cash_changed"), row.getBoolean("team")));
    }

    @Override
    public SetupChoices choices(UUID businessId) {
        return tenancy.open(businessId).jdbc().queryForObject(
                "SELECT works_alone, cash_confirmed, dismissed FROM business_setup",
                (row, index) -> new SetupChoices(row.getBoolean("works_alone"), row.getBoolean("cash_confirmed"), row.getBoolean("dismissed")));
    }

    @Override
    public void change(UUID businessId, UUID actorId, SetupChange change) {
        var database = tenancy.open(businessId);
        database.transaction().executeWithoutResult(status -> {
            var jdbc = database.jdbc();
            var current = jdbc.queryForObject(
                    "SELECT works_alone, cash_confirmed, dismissed FROM business_setup FOR UPDATE",
                    (row, index) -> new SetupChoices(row.getBoolean("works_alone"), row.getBoolean("cash_confirmed"), row.getBoolean("dismissed")));
            var choices = change.applyTo(current);
            jdbc.update(
                    "UPDATE business_setup SET works_alone = ?, cash_confirmed = ?, dismissed = ?",
                    choices.worksAlone(), choices.cashConfirmed(), choices.dismissed());
            audit.recordByUser(jdbc, actorId, "business.setup_changed", "business", businessId.toString());
        });
    }
}
