package com.businessplatform.taxregistry.adapter.out;

import com.businessplatform.taxregistry.RucRegistry.Taxpayer;
import com.businessplatform.taxregistry.application.port.RegistryStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

/** The registry in the central database: a live table for lookups, and a load table swapped in at the end. */
@Repository
class JdbcRegistryStore implements RegistryStore {

    private final JdbcTemplate control;
    private final TransactionTemplate transaction;

    JdbcRegistryStore(JdbcTemplate control, TransactionTemplate transaction) {
        this.control = control;
        this.transaction = transaction;
    }

    @Override
    public Optional<Taxpayer> find(String ruc) {
        return control.query("SELECT ruc, name, domicile, ubigeo, address FROM ruc_registry WHERE ruc = ?",
                (row, i) -> new Taxpayer(row.getString("ruc"), row.getString("name"), row.getString("domicile"), row.getString("ubigeo"),
                        row.getString("address")), ruc).stream().findFirst();
    }

    @Override
    public void beginLoad() {
        control.execute("DROP TABLE IF EXISTS ruc_registry_load");
        control.execute("CREATE UNLOGGED TABLE ruc_registry_load (LIKE ruc_registry INCLUDING DEFAULTS INCLUDING CONSTRAINTS)");
        control.execute("ALTER TABLE ruc_registry_load ADD CONSTRAINT ruc_registry_load_pkey PRIMARY KEY (ruc)");
    }

    /** Five thousand rows per statement, as arrays unnested by the database: plain JDBC, and fast. */
    @Override
    public void addToLoad(List<Taxpayer> batch) {
        if (batch.isEmpty()) {
            return;
        }
        control.update("""
                INSERT INTO ruc_registry_load (ruc, name, domicile, ubigeo, address)
                SELECT * FROM unnest(?::text[], ?::text[], ?::text[], ?::text[], ?::text[])
                ON CONFLICT (ruc) DO NOTHING
                """,
                batch.stream().map(Taxpayer::ruc).toArray(String[]::new),
                batch.stream().map(Taxpayer::name).toArray(String[]::new),
                batch.stream().map(Taxpayer::domicile).toArray(String[]::new),
                batch.stream().map(Taxpayer::ubigeo).toArray(String[]::new),
                batch.stream().map(Taxpayer::address).toArray(String[]::new));
    }

    @Override
    public void finishLoad(long taxpayers, Instant sourceDate) {
        transaction.executeWithoutResult(status -> {
            control.execute("DROP TABLE ruc_registry");
            control.execute("ALTER TABLE ruc_registry_load RENAME TO ruc_registry");
            control.execute("ALTER INDEX ruc_registry_load_pkey RENAME TO ruc_registry_pkey");
            control.update("UPDATE ruc_registry_state SET loaded_at = now(), source_date = ?, taxpayers = ?",
                    sourceDate == null ? null : Timestamp.from(sourceDate), taxpayers);
        });
    }

    @Override
    public void abandonLoad() {
        control.execute("DROP TABLE IF EXISTS ruc_registry_load");
    }

    @Override
    public long liveTaxpayers() {
        var count = control.queryForObject("SELECT taxpayers FROM ruc_registry_state", Long.class);
        return count == null ? 0 : count;
    }
}
