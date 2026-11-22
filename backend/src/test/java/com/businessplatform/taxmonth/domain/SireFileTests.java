package com.businessplatform.taxmonth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.taxmonth.domain.SireFile.Book;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

public class SireFileTests {

    /** 26 fields of a purchases (RCE) row, as SUNAT lays them out. */
    public static String purchase(String series, String number, String supplierRuc, String supplier, String igv, String total) {
        return String.join("|", "20100070970", "BODEGA SAC", "202610", "CAR123", "15/10/2026", "", "01", series, "", number, "", "6", supplierRuc,
                supplier, "100.00", igv, "", "", "", "", "", "", "", "", total, "PEN") + "|";
    }

    static final String PURCHASE_TITLES = "RUC|Apellidos y Nombres o Razón social|Periodo|CAR SUNAT|Fecha de emisión|Fecha Vcto/Pago|Tipo CP/Doc.|"
            + "Serie del CDP|Año|Nro CP o Doc. Nro Inicial (Rango)|Nro Final (Rango)|Tipo Doc Identidad|Nro Doc Identidad|"
            + "Apellidos Nombres/ Razón Social|BI Gravado DG|IGV / IPM DG|BI Gravado DGNG|IGV / IPM DGNG|BI Gravado DNG|IGV / IPM DNG|"
            + "Valor Adq. NG|ISC|ICBPER|Otros Trib/ Cargos|Total CP|Moneda";

    @Test
    void readsAPurchasesProposalWithTitles() {
        var text = PURCHASE_TITLES + "\r\n" + purchase("F001", "00000123", "20512345678", "DISTRIBUIDORA SAC", "18.00", "118.00") + "\r\n";
        var file = SireFile.read("propuesta.txt", text.getBytes(StandardCharsets.UTF_8));
        assertThat(file.book()).isEqualTo(Book.RCE);
        assertThat(file.ruc()).isEqualTo("20100070970");
        assertThat(file.period()).isEqualTo(YearMonth.of(2026, 10));
        var entry = file.entries().getFirst();
        assertThat(entry.number()).isEqualTo(123);
        assertThat(entry.counterpartDoc()).isEqualTo("20512345678");
        assertThat(entry.taxCents()).isEqualTo(1_800);
        assertThat(entry.totalCents()).isEqualTo(11_800);
        assertThat(entry.issued()).isEqualTo(LocalDate.of(2026, 10, 15));
    }

    @Test
    void readsASalesProposalInsideAZipWithoutTitlesAndInWindows1252() throws Exception {
        var sale = String.join("|", "20100070970", "BODEGA SAC", "202610", "CAR1", "03/10/2026", "", "03", "B001", "45", "", "1", "46779354",
                "MUÑOZ PÉREZ", "", "100.00", "", "18.00", "", "", "", "", "", "", "", "", "118.00", "PEN");
        var zipped = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipped)) {
            zip.putNextEntry(new ZipEntry("LE2010007097020261000140400OIM2.txt"));
            zip.write(sale.getBytes(Charset.forName("windows-1252")));
            zip.putNextEntry(new ZipEntry("leeme.pdf"));
            zip.write(new byte[] {1, 2, 3});
        }
        var file = SireFile.read("propuesta.zip", zipped.toByteArray());
        assertThat(file.book()).isEqualTo(Book.RVIE);
        assertThat(file.entries().getFirst().counterpartName()).isEqualTo("MUÑOZ PÉREZ");
        assertThat(file.entries().getFirst().taxCents()).isEqualTo(1_800);
    }

    private static String sale(String period) {
        return String.join("|", "20100070970", "BODEGA SAC", period, "CAR1", "03/10/2026", "", "03", "B001", "45", "", "1", "46779354",
                "CLIENTE", "", "100.00", "", "18.00", "", "", "", "", "", "", "", "", "1,118.00", "PEN");
    }

    @Test
    void knowsTheRecordByItsNameOrTitlesAndToleratesMarksAndThousands() {
        var bom = "﻿" + sale("202610");
        assertThat(SireFile.read("mis ventas RVIE.txt", bom.getBytes(StandardCharsets.UTF_8)).book()).isEqualTo(Book.RVIE);
        var titled = "RUC|Razón social|Periodo|CAR|Fecha|Vcto|Tipo|Serie|Nro CP|x\n" + sale("20261000");
        var file = SireFile.read("cualquiera.txt", titled.getBytes(StandardCharsets.UTF_8));
        assertThat(file.book()).isEqualTo(Book.RVIE);
        assertThat(file.entries().getFirst().totalCents()).isEqualTo(111_800);
        assertThat(SireFile.read("LE2010007097020261000080400021.txt", purchase("F001", "5", "20512345678", "X", "", "")
                .getBytes(StandardCharsets.UTF_8)).entries().getFirst().totalCents()).isZero();
    }

    @Test
    void refusesBrokenRowsAndZips() throws Exception {
        assertThatThrownBy(() -> SireFile.read("RVIE.txt", "RUC|a|b|c|d|e|f|g|h|i\n\n".getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("no trae comprobantes");
        assertThatThrownBy(() -> SireFile.read("RVIE.txt", sale("202613").getBytes(StandardCharsets.UTF_8))).hasMessageContaining("periodo");
        assertThatThrownBy(() -> SireFile.read("RVIE.txt", sale("202610").replace("03/10/2026", "2026-10-03").getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("fecha");
        assertThatThrownBy(() -> SireFile.read("RVIE.txt", sale("202610").replace("|45|", "|4X5|").getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("número");
        assertThatThrownBy(() -> SireFile.read("x.zip", zip("leeme.pdf", "hola"))).hasMessageContaining("ningún archivo .txt");
        assertThatThrownBy(() -> SireFile.read("x.zip", new byte[] {'P', 'K', 9, 9, 9})).isInstanceOf(DomainException.class);
        var both = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(both)) {
            zip.putNextEntry(new ZipEntry("RVIE.txt"));
            zip.write(sale("202610").getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("RCE.txt"));
            zip.write(purchase("F001", "1", "20512345678", "X", "0", "1").getBytes(StandardCharsets.UTF_8));
        }
        assertThatThrownBy(() -> SireFile.read("x.zip", both.toByteArray())).hasMessageContaining("mezcla");
        var twoMonths = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(twoMonths)) {
            zip.putNextEntry(new ZipEntry("dir/RVIE-1.txt"));
            zip.write(sale("202610").getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("dir/RVIE-2.txt"));
            zip.write(sale("202610").getBytes(StandardCharsets.UTF_8));
        }
        assertThat(SireFile.read("x.zip", twoMonths.toByteArray()).entries()).hasSize(2);
    }

    private static byte[] zip(String name, String text) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    @Test
    void refusesWhatItDoesNotUnderstand() {
        assertThatThrownBy(() -> SireFile.read("x.txt", new byte[0])).isInstanceOf(DomainException.class);
        // Without titles nor a SUNAT file name it does not guess which record it is.
        assertThatThrownBy(() -> SireFile.read("mis compras.txt", purchase("F001", "1", "20512345678", "X", "0", "1").getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("compras o el de ventas");
        assertThatThrownBy(() -> SireFile.read("RCE.txt", "20100070970|A|202610|x".getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("campos");
        var mixed = purchase("F001", "1", "20512345678", "X", "0", "1") + "\n" + purchase("F001", "2", "20512345678", "X", "0", "1").replace("202610", "202609");
        assertThatThrownBy(() -> SireFile.read("RCE.txt", mixed.getBytes(StandardCharsets.UTF_8))).hasMessageContaining("meses distintos");
        assertThatThrownBy(() -> SireFile.read("RCE.txt", purchase("F001", "1", "20512345678", "X", "abc", "1").getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("monto");
        assertThatThrownBy(() -> SireFile.read("RCE.txt", new byte[SireFile.MAX_BYTES + 1])).hasMessageContaining("5 MB");
    }
}
