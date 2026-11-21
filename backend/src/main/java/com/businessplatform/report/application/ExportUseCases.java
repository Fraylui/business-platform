package com.businessplatform.report.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.report.application.port.ExportStore;
import com.businessplatform.report.application.port.ExportStore.Sheet;
import com.businessplatform.report.domain.Csv;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

/**
 * The business's data is the business's: one file with what it recorded, to keep, to give its accountant or to take
 * elsewhere. It holds costs, customers and suppliers, so only the owner, or whoever exports with access to every branch
 * and their costs, may download it. The file is written while it is read, so a long history never fills the server's
 * memory.
 */
@Service
public class ExportUseCases {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");

    private static final String README = """
            Datos de tu negocio
            ===================

            Cada archivo .csv se abre con Excel o Google Sheets.

            productos.csv              Cada producto con sus presentaciones y precios.
            stock.csv                  Lo que hay en cada local, con su valor a lo que costó.
            ventas.csv                 Cada venta: fecha, local, quién vendió y total.
            ventas-detalle.csv         Lo que se vendió en cada venta.
            ventas-pagos.csv           Cómo se pagó cada venta.
            devoluciones.csv           Anulaciones y devoluciones: réstalas de las ventas para saber lo que de verdad entró.
            clientes.csv               Tus clientes.
            proveedores.csv            Tus proveedores.
            compras.csv                Cada compra a proveedores.
            compras-detalle.csv        Lo que se compró en cada compra.
            movimientos-de-stock.csv   Cada entrada y salida de mercadería.

            Aún no incluye los movimientos de caja ni el fiado de clientes; esos se ven en Caja y en Clientes.
            Las cantidades llevan punto decimal y los montos están en soles.
            """;

    /** A download that never started stops blocking the next one after this long. */
    private static final Duration ABANDONED_AFTER = Duration.ofMinutes(30);

    /** Exports running now, by business and when they began, so a slow download can never take every connection of the business. */
    private final Map<UUID, Instant> running = new ConcurrentHashMap<>();

    private final ExportStore store;
    private final Clock clock;

    public ExportUseCases(ExportStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Checked before anything is written, so a refusal is a clear answer and never half a file. */
    public String fileNameFor(AccessContext context) {
        var allowed = context.owner()
                || (context.allBranches() && context.has(Permission.DATA_EXPORT) && context.has(Permission.COST_VIEW));
        if (!allowed) {
            throw DomainException.forbidden();
        }
        var now = clock.instant();
        var started = running.compute(context.businessId(), (business, since) -> since == null || since.plus(ABANDONED_AFTER).isBefore(now) ? now : since);
        if (!started.equals(now)) {
            throw new DomainException(Kind.CONFLICT, "EXPORT_RUNNING", "Ya se está descargando. Espera a que termine.");
        }
        return "datos-del-negocio-%s.zip".formatted(LocalDate.now(clock.withZone(BUSINESS_ZONE)));
    }



    /** Writes the file started by {@link #fileNameFor}, and frees the business for its next export when done. */
    public void write(UUID businessId, OutputStream target) {
        try {
            writeAll(businessId, target);
        } finally {
            running.remove(businessId);
        }
    }

    private void writeAll(UUID businessId, OutputStream target) {
        try (var zip = new ZipOutputStream(target, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("LEEME.txt"));
            zip.write(README.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            store.inOnePicture(businessId, () -> {
                for (var sheet : Sheet.values()) {
                    writeSheet(zip, businessId, sheet);
                }
                return null;
            });
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private void writeSheet(ZipOutputStream zip, UUID businessId, Sheet sheet) {
        try {
            zip.putNextEntry(new ZipEntry(sheet.fileName()));
            zip.write(Csv.START);
            store.read(businessId, sheet, new ExportStore.Rows() {
                @Override
                public void header(List<String> names) {
                    write(zip, Csv.line(names));
                }

                @Override
                public void row(List<String> values) {
                    write(zip, Csv.line(values));
                }
            });
            zip.closeEntry();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void write(ZipOutputStream zip, String line) {
        try {
            zip.write(line.getBytes(StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
