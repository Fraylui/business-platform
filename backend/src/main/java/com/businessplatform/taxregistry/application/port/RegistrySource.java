package com.businessplatform.taxregistry.application.port;

import java.io.IOException;
import java.io.Reader;
import java.time.Instant;

/** Where the registry comes from: SUNAT's daily file, read as it downloads, never kept whole on disk or in memory. */
public interface RegistrySource {

    /** The text of the registry and the date SUNAT gave the file. The caller closes it. */
    record Download(Reader text, Instant publishedAt) implements AutoCloseable {

        @Override
        public void close() throws IOException {
            text.close();
        }
    }

    Download open() throws IOException;
}
