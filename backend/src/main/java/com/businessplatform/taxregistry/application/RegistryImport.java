package com.businessplatform.taxregistry.application;

import com.businessplatform.taxregistry.RucRegistry;
import com.businessplatform.taxregistry.RucRegistry.Taxpayer;
import com.businessplatform.taxregistry.application.port.RegistrySource;
import com.businessplatform.taxregistry.application.port.RegistryStore;
import com.businessplatform.taxregistry.domain.RegistryLine;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Loads SUNAT's registry line by line, in batches, into a table of its own, and replaces the live registry only when
 * the whole file was read and it looks complete. A failed or truncated download leaves the previous registry in place.
 */
@Service
public class RegistryImport implements RucRegistry {

    private static final Logger LOG = LoggerFactory.getLogger(RegistryImport.class);
    private static final Pattern RUC = Pattern.compile("\\d{11}");
    static final int BATCH = 5_000;

    private final RegistryStore store;
    private final RegistrySource source;
    private final long minimumTaxpayers;
    private final AtomicBoolean running = new AtomicBoolean();

    public RegistryImport(RegistryStore store, RegistrySource source, @Value("${platform.ruc-registry.minimum-taxpayers:1000000}") long minimumTaxpayers) {
        this.store = store;
        this.source = source;
        this.minimumTaxpayers = minimumTaxpayers;
    }

    @Override
    public Optional<Taxpayer> find(String ruc) {
        return ruc != null && RUC.matcher(ruc).matches() ? store.find(ruc) : Optional.empty();
    }

    /** Runs one load. Returns how many active taxpayers went live, or zero when the load was refused or already running. */
    public long run() {
        if (!running.compareAndSet(false, true)) {
            return 0;
        }
        var started = System.nanoTime();
        try (var download = source.open(); var reader = new BufferedReader(download.text(), 1 << 16)) {
            store.beginLoad();
            var batch = new ArrayList<Taxpayer>(BATCH);
            long loaded = 0;
            String line;
            while ((line = reader.readLine()) != null) {
                var taxpayer = RegistryLine.parse(line);
                if (taxpayer.isEmpty()) {
                    continue;
                }
                batch.add(taxpayer.get());
                if (batch.size() == BATCH) {
                    store.addToLoad(batch);
                    loaded += batch.size();
                    batch.clear();
                }
            }
            store.addToLoad(batch);
            loaded += batch.size();
            if (loaded < minimumTaxpayers) {
                store.abandonLoad();
                LOG.warn("The RUC registry looked incomplete ({} active taxpayers); the previous one stays live", loaded);
                return 0;
            }
            store.finishLoad(loaded, download.publishedAt());
            LOG.info("The RUC registry was loaded: {} active taxpayers in {} s", loaded, (System.nanoTime() - started) / 1_000_000_000);
            return loaded;
        } catch (IOException | RuntimeException failure) {
            try {
                store.abandonLoad();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            LOG.warn("The RUC registry could not be loaded; the previous one stays live", failure);
            return 0;
        } finally {
            running.set(false);
        }
    }

    public boolean isEmpty() {
        return store.liveTaxpayers() == 0;
    }
}
