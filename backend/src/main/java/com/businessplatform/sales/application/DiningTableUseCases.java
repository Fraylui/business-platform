package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.application.port.DiningTableStore;
import com.businessplatform.sales.domain.DiningTableModels.TableLayout;
import com.businessplatform.sales.domain.DiningTableModels.TableLayoutEntry;
import com.businessplatform.sales.domain.DiningTableModels.TableView;
import com.businessplatform.sales.domain.DiningTableRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The tables of each branch. Waiters and cashiers see them; whoever configures the business lays them out. */
@Service
public class DiningTableUseCases {

    private final DiningTableStore store;

    public DiningTableUseCases(DiningTableStore store) {
        this.store = store;
    }

    /** A branch that never had tables starts with Mesa 1 to Mesa 6 the first time someone looks. */
    public List<TableView> tables(AccessContext context, UUID branchId) {
        requireEnabled(context);
        requireServer(context, branchId);
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            requireBranch(businessId, branchId);
            if (store.neverHadTables(businessId, branchId)) {
                store.lockBranchTables(businessId, branchId);
                if (store.neverHadTables(businessId, branchId)) {
                    var names = DiningTableRules.defaultNames();
                    for (var position = 0; position < names.size(); position++) {
                        store.insert(businessId, branchId, names.get(position), position);
                    }
                }
            }
            return store.tables(businessId, branchId);
        });
    }

    /** Replaces the layout: names and order as given; tables left out are removed unless an order is open on them. */
    public List<TableView> saveLayout(AccessContext context, UUID branchId, TableLayout layout) {
        requireEnabled(context);
        if (!context.allows(Permission.BUSINESS_CONFIGURE, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var entries = DiningTableRules.checkLayout(layout == null ? null : layout.tables());
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            requireBranch(businessId, branchId);
            store.lockBranchTables(businessId, branchId);
            var keep = entries.stream().map(TableLayoutEntry::id).filter(Objects::nonNull).toList();
            for (var id : keep) {
                if (!store.activeTableOf(businessId, branchId, id)) {
                    throw DomainException.notFound();
                }
            }
            for (var table : store.tables(businessId, branchId)) {
                if (!keep.contains(table.id()) && store.hasOpenOrder(businessId, table.id())) {
                    throw new DomainException(Kind.CONFLICT, "TABLE_IN_USE", "%s tiene una cuenta abierta. Cóbrala antes de quitarla.".formatted(table.name()));
                }
            }
            store.deactivateAllBut(businessId, branchId, keep);
            for (var position = 0; position < entries.size(); position++) {
                var entry = entries.get(position);
                if (entry.id() == null) {
                    store.insert(businessId, branchId, entry.name(), position);
                } else {
                    store.update(businessId, entry.id(), entry.name(), position);
                }
            }
            return store.tables(businessId, branchId);
        });
    }

    void requireEnabled(AccessContext context) {
        if (!store.tableServiceEnabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "TABLES_NOT_ENABLED", "Este negocio no tiene activadas las mesas.");
        }
    }

    /** Waiters, cashiers and whoever configures the branch see its tables; to anyone else the branch does not exist. */
    private static void requireServer(AccessContext context, UUID branchId) {
        var person = context.personId();
        if (!context.allows(Permission.TABLES_SERVE, branchId, person) && !context.allows(Permission.SALES_SELL, branchId, person)
                && !context.allows(Permission.BUSINESS_CONFIGURE, branchId, person)) {
            throw DomainException.notFound();
        }
    }

    private void requireBranch(UUID businessId, UUID branchId) {
        if (!store.branchExists(businessId, branchId)) {
            throw DomainException.notFound();
        }
    }
}
