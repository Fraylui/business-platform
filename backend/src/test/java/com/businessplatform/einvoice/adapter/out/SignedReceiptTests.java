package com.businessplatform.einvoice.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.domain.AmountInWords;
import com.businessplatform.einvoice.domain.EInvoiceModels.Buyer;
import com.businessplatform.einvoice.domain.EInvoiceModels.DocumentType;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineInput;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

class SignedReceiptTests {

    private static final char[] PASSWORD = "prueba123".toCharArray();
    private static final ReceiptDocument.Issuer ISSUER =
            new ReceiptDocument.Issuer("20100070970", "Bodega Rosita E.I.R.L.", "Bodega Rosita", "Jr. Callao 123, Huamanga", "050101");

    private final Ubl21Writer writer = new Ubl21Writer();
    private final XmlDsigSigner signer = new XmlDsigSigner();

    @Test
    void signsAnInvoiceThatAnyoneCanVerify() throws Exception {
        var signed = signer.sign(writer.write(invoice()), certificate(), PASSWORD);
        var doc = parse(signed.xml());

        assertThat(verify(doc)).isTrue();
        assertThat(signed.digest()).isNotBlank().isEqualTo(text(doc, "//*[local-name()='DigestValue']"));
        assertThat(text(doc, "/*/*[local-name()='ID']")).isEqualTo("F001-7");
        assertThat(text(doc, "//*[local-name()='InvoiceTypeCode']")).isEqualTo("01");
        assertThat(text(doc, "//*[local-name()='AccountingCustomerParty']//*[local-name()='ID']")).isEqualTo("10467793549");
        assertThat(text(doc, "//*[local-name()='LegalMonetaryTotal']/*[local-name()='PayableAmount']")).isEqualTo("33.40");
        assertThat(text(doc, "/*/*[local-name()='TaxTotal']/*[local-name()='TaxAmount']")).isEqualTo("3.95");
        assertThat(text(doc, "//*[local-name()='Note']")).isEqualTo("SON TREINTA Y TRES CON 40/100 SOLES");
        assertThat(text(doc, "//*[local-name()='PaymentMeansID']")).isEqualTo("Contado");
        assertThat(text(doc, "(//*[local-name()='InvoiceLine'])[1]/*[local-name()='Price']/*[local-name()='PriceAmount']")).isEqualTo("8.475");
    }

    @Test
    void anyChangeAfterSigningBreaksTheSignature() throws Exception {
        var signed = signer.sign(writer.write(invoice()), certificate(), PASSWORD);
        var tampered = new String(signed.xml(), StandardCharsets.UTF_8).replace(">33.40<", ">3.40<");

        assertThat(verify(parse(tampered.getBytes(StandardCharsets.UTF_8)))).isFalse();
    }

    @Test
    void writesWhatTheBuyerTypedAsTextNeverAsMarkup() throws Exception {
        var buyer = new Buyer(DocumentType.DNI, "46779354", "</cbc:RegistrationName><x>&\"");
        var doc = parse(signer.sign(writer.write(receipt(buyer)), certificate(), PASSWORD).xml());

        assertThat(text(doc, "//*[local-name()='AccountingCustomerParty']//*[local-name()='RegistrationName']")).isEqualTo("</cbc:RegistrationName><x>&\"");
        assertThat(doc.getElementsByTagName("x").getLength()).isZero();
    }

    @Test
    void aCreditNotePointsToWhatItCorrects() throws Exception {
        var totals = EInvoiceRules.totals(List.of(new LineInput(1000, 590, 590, TaxTreatment.TAXED, 1_800)));
        var note = new ReceiptDocument(ISSUER, ReceiptKind.CREDIT_NOTE, "FC01", 1, LocalDate.of(2026, 11, 24), LocalTime.NOON,
                new Buyer(DocumentType.RUC, "10467793549", "Juan Pérez"), List.of(new ReceiptDocument.Line("P2", "Leche", "NIU")),
                totals, new ReceiptDocument.Correction(ReceiptKind.INVOICE, "F001", 7, "07", "Devolución de un producto"));
        var doc = parse(signer.sign(writer.write(note), certificate(), PASSWORD).xml());

        assertThat(doc.getDocumentElement().getLocalName()).isEqualTo("CreditNote");
        assertThat(verify(doc)).isTrue();
        assertThat(text(doc, "//*[local-name()='DiscrepancyResponse']/*[local-name()='ResponseCode']")).isEqualTo("07");
        assertThat(text(doc, "//*[local-name()='InvoiceDocumentReference']/*[local-name()='ID']")).isEqualTo("F001-7");
        assertThat(text(doc, "//*[local-name()='CreditedQuantity']")).isEqualTo("1");
    }

    @Test
    void anInvoiceOnCreditSaysWhatIsOwedAndWhen() throws Exception {
        var cash = invoice();
        var onCredit = new ReceiptDocument(cash.issuer(), cash.kind(), cash.series(), cash.number(), cash.issueDate(), cash.issueTime(), cash.buyer(),
                cash.lines(), cash.totals(), null, new ReceiptDocument.Credit(2_000, LocalDate.of(2026, 12, 8)));
        var doc = parse(signer.sign(writer.write(onCredit), certificate(), PASSWORD).xml());

        assertThat(verify(doc)).isTrue();
        assertThat(text(doc, "(//*[local-name()='PaymentTerms'])[1]/*[local-name()='PaymentMeansID']")).isEqualTo("Credito");
        assertThat(text(doc, "(//*[local-name()='PaymentTerms'])[1]/*[local-name()='Amount']")).isEqualTo("20.00");
        assertThat(text(doc, "(//*[local-name()='PaymentTerms'])[2]/*[local-name()='PaymentMeansID']")).isEqualTo("Cuota001");
        assertThat(text(doc, "(//*[local-name()='PaymentTerms'])[2]/*[local-name()='PaymentDueDate']")).isEqualTo("2026-12-08");
        assertThat(text(doc, "//*[local-name()='PaymentMeansID']")).isNotEqualTo("Contado");

        // Only an invoice goes on credit, never for more than its total, and always due after the day it is issued.
        var receipt = receipt(Buyer.anonymous());
        assertThatThrownBy(() -> new ReceiptDocument(receipt.issuer(), receipt.kind(), "B001", 1, receipt.issueDate(), receipt.issueTime(),
                receipt.buyer(), receipt.lines(), receipt.totals(), null, new ReceiptDocument.Credit(100, LocalDate.of(2026, 12, 8))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReceiptDocument(cash.issuer(), cash.kind(), "F001", 1, cash.issueDate(), cash.issueTime(), cash.buyer(),
                cash.lines(), cash.totals(), null, new ReceiptDocument.Credit(999_999, LocalDate.of(2026, 12, 8))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReceiptDocument(cash.issuer(), cash.kind(), "F001", 1, cash.issueDate(), cash.issueTime(), cash.buyer(),
                cash.lines(), cash.totals(), null, new ReceiptDocument.Credit(100, cash.issueDate())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAWrongPasswordInPlainWords() {
        assertThatThrownBy(() -> signer.inspect(certificate(), "otra".toCharArray()))
                .isInstanceOf(DomainException.class).hasMessageContaining("contraseña");
        var facts = signer.inspect(certificate(), PASSWORD);
        assertThat(facts.validUntil()).isAfter(facts.validFrom());
        assertThat(facts.subject()).contains("Negocio de Prueba");
    }

    @Test
    void writesAmountsInWords() {
        assertThat(AmountInWords.soles(0)).isEqualTo("SON CERO CON 00/100 SOLES");
        assertThat(AmountInWords.soles(10_000)).isEqualTo("SON CIEN CON 00/100 SOLES");
        assertThat(AmountInWords.soles(12_050)).isEqualTo("SON CIENTO VEINTE CON 50/100 SOLES");
        assertThat(AmountInWords.soles(2_100_000)).isEqualTo("SON VEINTIUN MIL CON 00/100 SOLES");
        assertThat(AmountInWords.soles(100_000)).isEqualTo("SON MIL CON 00/100 SOLES");
        assertThat(AmountInWords.soles(3_100_000_00L)).isEqualTo("SON TRES MILLONES CIEN MIL CON 00/100 SOLES");
        assertThat(AmountInWords.soles(100_000_000)).isEqualTo("SON UN MILLON CON 00/100 SOLES");
    }

    private static ReceiptDocument invoice() {
        var totals = EInvoiceRules.totals(List.of(
                new LineInput(2000, 1_000, 2000, TaxTreatment.TAXED, 1_800),
                new LineInput(1000, 590, 590, TaxTreatment.TAXED, 1_800),
                new LineInput(3000, 250, 750, TaxTreatment.EXEMPT, 0)));
        return new ReceiptDocument(ISSUER, ReceiptKind.INVOICE, "F001", 7, LocalDate.of(2026, 11, 23), LocalTime.of(10, 15),
                new Buyer(DocumentType.RUC, "10467793549", "Juan Pérez"),
                List.of(new ReceiptDocument.Line("P1", "Arroz 1 kg", "NIU"), new ReceiptDocument.Line("P2", "Leche", "NIU"),
                        new ReceiptDocument.Line(null, "Libro escolar", "NIU")),
                totals, null);
    }

    private static ReceiptDocument receipt(Buyer buyer) {
        var totals = EInvoiceRules.totals(List.of(new LineInput(1000, 1_000, 1000, TaxTreatment.TAXED, 1_800)));
        return new ReceiptDocument(ISSUER, ReceiptKind.RECEIPT, "B001", 1, LocalDate.of(2026, 11, 23), LocalTime.NOON,
                buyer, List.of(new ReceiptDocument.Line("P1", "Arroz", "NIU")), totals, null);
    }

    private static byte[] certificate() {
        try (var in = SignedReceiptTests.class.getResourceAsStream("/einvoice/test-certificate.p12")) {
            return in.readAllBytes();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Document parse(byte[] xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private static boolean verify(Document doc) throws Exception {
        var store = KeyStore.getInstance("PKCS12");
        store.load(new ByteArrayInputStream(certificate()), PASSWORD);
        var key = ((X509Certificate) store.getCertificate("firma")).getPublicKey();
        var node = doc.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature").item(0);
        var context = new DOMValidateContext(key, node);
        return XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(context).validate(context);
    }

    private static String text(Document doc, String xpath) throws Exception {
        return XPathFactory.newInstance().newXPath().evaluate(xpath, doc);
    }
}
