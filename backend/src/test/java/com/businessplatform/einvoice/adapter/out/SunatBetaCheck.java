package com.businessplatform.einvoice.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Access;
import com.businessplatform.einvoice.domain.EInvoiceModels.Buyer;
import com.businessplatform.einvoice.domain.EInvoiceModels.DocumentType;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineInput;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Sends real documents to SUNAT's public test environment, with a RUC that belongs to nobody. It reaches the
 * internet, so it runs only when asked: {@code -DsunatBeta=true -Dtest=SunatBetaCheck}.
 */
@EnabledIfSystemProperty(named = "sunatBeta", matches = "true")
class SunatBetaCheck {

    private static final ReceiptDocument.Issuer ISSUER =
            new ReceiptDocument.Issuer("20000000001", "EMPRESA DE PRUEBAS S.A.C.", "Prueba", "JR. CALLAO 123", "050101");

    private final SunatSoapChannel channel = new SunatSoapChannel(
            "https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService", "https://invalid.example", Duration.ofSeconds(60));

    @Test
    void sunatAcceptsOurInvoiceAndCreditNote() throws Exception {
        var today = LocalDate.now(ZoneId.of("America/Lima"));
        var number = 1 + System.currentTimeMillis() / 1000 % 9_999_998;
        var totals = EInvoiceRules.totals(List.of(
                new LineInput(2_000, 1_000, 2_000, TaxTreatment.TAXED, 1_800),
                new LineInput(1_500, 400, 600, TaxTreatment.EXEMPT, 0)));
        var invoice = new ReceiptDocument(ISSUER, ReceiptKind.INVOICE, "F001", number, today, LocalTime.now(ZoneId.of("America/Lima")).withNano(0),
                new Buyer(DocumentType.RUC, "20100070970", "CLIENTE DE PRUEBA S.A."),
                List.of(new ReceiptDocument.Line("P1", "Arroz 1 kg", "NIU"), new ReceiptDocument.Line("P2", "Papa", "KGM")), totals, null);
        var answer = send(invoice);
        System.out.println("Factura: " + answer.code() + " " + answer.description() + " " + answer.notes());
        assertThat(EInvoiceRules.outcome(answer.code()).name()).isIn("ACCEPTED", "OBSERVED");

        var noteTotals = EInvoiceRules.totals(List.of(new LineInput(1_000, 1_000, 1_000, TaxTreatment.TAXED, 1_800)));
        var note = new ReceiptDocument(ISSUER, ReceiptKind.CREDIT_NOTE, "FC01", number, today, LocalTime.now(ZoneId.of("America/Lima")).withNano(0),
                invoice.buyer(), List.of(new ReceiptDocument.Line("P1", "Arroz 1 kg", "NIU")), noteTotals,
                new ReceiptDocument.Correction(ReceiptKind.INVOICE, "F001", number, "07", "Devolucion por item"));
        var noteAnswer = send(note);
        System.out.println("Nota de credito: " + noteAnswer.code() + " " + noteAnswer.description() + " " + noteAnswer.notes());
        assertThat(EInvoiceRules.outcome(noteAnswer.code()).name()).isIn("ACCEPTED", "OBSERVED");
    }

    private com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer send(ReceiptDocument document) throws Exception {
        byte[] certificate;
        try (var in = SunatBetaCheck.class.getResourceAsStream("/einvoice/test-certificate.p12")) {
            certificate = in.readAllBytes();
        }
        var signed = new XmlDsigSigner().sign(new Ubl21Writer().write(document), certificate, "prueba123".toCharArray());
        return channel.sendBill(new Access(false, ISSUER.ruc(), null, null), document.fileName(), signed.xml());
    }
}
