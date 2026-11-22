package com.businessplatform.taxregistry.adapter.out;

import com.businessplatform.taxregistry.application.port.RegistrySource;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * SUNAT's zipped registry, read while it downloads: the zip is unpacked as a stream and its text decoded as
 * ISO-8859-1, the encoding SUNAT uses. The address comes from configuration, never from a user.
 */
@Component
class HttpRegistrySource implements RegistrySource {

    private final URI url;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build();

    HttpRegistrySource(@Value("${platform.ruc-registry.url:https://www.sunat.gob.pe/descargaPRR/padron_reducido_ruc.zip}") String url) {
        this.url = URI.create(url);
    }

    @Override
    public Download open() throws IOException {
        var request = HttpRequest.newBuilder(url).timeout(Duration.ofHours(1)).GET().build();
        HttpResponse<java.io.InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("The registry download was interrupted", exception);
        }
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("SUNAT answered " + response.statusCode() + " for the registry");
        }
        var zip = new ZipInputStream(response.body());
        var entry = zip.getNextEntry();
        while (entry != null && !entry.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".txt")) {
            entry = zip.getNextEntry();
        }
        if (entry == null) {
            zip.close();
            throw new IOException("The registry zip holds no text file");
        }
        var published = response.headers().firstValue("Last-Modified")
                .map(value -> ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
                .orElse(Instant.now());
        return new Download(new InputStreamReader(zip, StandardCharsets.ISO_8859_1), published);
    }
}
