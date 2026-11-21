package com.businessplatform.report.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.report.application.ReportUseCases.Download;
import com.businessplatform.report.application.port.ExportStore;
import com.businessplatform.report.application.port.ExportStore.Sheet;
import com.businessplatform.report.domain.Csv;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

/**
 * The business's data is the business's: one file with everything it recorded, to keep, to give its accountant or to
 * take elsewhere. It holds costs, customers and suppliers, so only the owner, or whoever exports with access to every
 * branch and their costs, may download it.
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
            clientes.csv               Tus clientes.
            proveedores.csv            Tus proveedores.
            compras.csv                Cada compra a proveedores.
            compras-detalle.csv        Lo que se compró en cada compra.
            movimientos-de-stock.csv   Cada entrada y salida de mercadería.

            Las cantidades llevan punto decimal y los montos están en soles.
            """;

    private final ExportStore store;
    private final Clock clock;

    public ExportUseCases(ExportStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public Download everything(AccessContext context) {
        var allowed = context.owner()
                || (context.allBranches() && context.has(Permission.DATA_EXPORT) && context.has(Permission.COST_VIEW));
        if (!allowed) {
            throw DomainException.forbidden();
        }
        var zip = new ByteArrayOutputStream();
        try (var out = new ZipOutputStream(zip, StandardCharsets.UTF_8)) {
            add(out, "LEEME.txt", README.getBytes(StandardCharsets.UTF_8));
            for (var sheet : Sheet.values()) {
                var table = store.table(context.businessId(), sheet);
                add(out, sheet.fileName(), Csv.of(table.header(), table.rows()));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return new Download("datos-del-negocio-%s.zip".formatted(LocalDate.now(clock.withZone(BUSINESS_ZONE))), zip.toByteArray());
    }

    private static void add(ZipOutputStream out, String name, byte[] content) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(content);
        out.closeEntry();
    }
}
