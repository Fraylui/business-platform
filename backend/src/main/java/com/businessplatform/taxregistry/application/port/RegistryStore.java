package com.businessplatform.taxregistry.application.port;

import com.businessplatform.taxregistry.RucRegistry.Taxpayer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The registry in the central database. A load fills a table of its own and replaces the live one only at the end. */
public interface RegistryStore {

    Optional<Taxpayer> find(String ruc);

    /** Starts a fresh load table, leaving the live registry untouched. */
    void beginLoad();

    void addToLoad(List<Taxpayer> batch);

    /** Puts the load table live in one step and records when and from what. */
    void finishLoad(long taxpayers, Instant sourceDate);

    /** Throws the load table away; the live registry stays as it was. */
    void abandonLoad();

    long liveTaxpayers();
}
