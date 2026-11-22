package com.businessplatform.einvoice.adapter.out;

import com.businessplatform.einvoice.application.port.UblWriter;
import com.businessplatform.einvoice.domain.AmountInWords;
import com.businessplatform.einvoice.domain.DailySummary;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineAmounts;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Writes receipts, invoices and credit notes in UBL 2.1 as the tax office's programmer manual lays them out. Every
 * value goes through the DOM, so no text a user typed can ever change the structure of the document.
 */
@Component
public class Ubl21Writer implements UblWriter {

    static final String CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    static final String CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    static final String EXT = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";
    static final String DS = "http://www.w3.org/2000/09/xmldsig#";
    private static final String INVOICE_NS = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    private static final String CREDIT_NOTE_NS = "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2";
    private static final String CURRENCY = "PEN";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    @Override
    public Document write(ReceiptDocument receipt) {
        var note = receipt.kind() == ReceiptKind.CREDIT_NOTE;
        var doc = newDocument();
        var root = doc.createElementNS(note ? CREDIT_NOTE_NS : INVOICE_NS, note ? "CreditNote" : "Invoice");
        // Declared by hand: the signature is computed over the tree, and a declaration the serializer adds later would break it.
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns", note ? CREDIT_NOTE_NS : INVOICE_NS);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:cac", CAC);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:cbc", CBC);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:ds", DS);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:ext", EXT);
        doc.appendChild(root);
        var x = new Xml(doc);

        // The signature is placed here later, inside the only extension.
        var extensions = x.child(root, EXT, "ext:UBLExtensions");
        x.child(x.child(extensions, EXT, "ext:UBLExtension"), EXT, "ext:ExtensionContent");

        x.text(root, "UBLVersionID", "2.1");
        x.text(root, "CustomizationID", "2.0");
        x.text(root, "ID", receipt.id());
        x.text(root, "IssueDate", receipt.issueDate().toString());
        x.text(root, "IssueTime", receipt.issueTime().format(TIME));
        if (!note) {
            x.text(root, "InvoiceTypeCode", receipt.kind().code()).setAttribute("listID", "0101");
        }
        x.text(root, "Note", AmountInWords.soles(receipt.totals().payableCents())).setAttribute("languageLocaleID", "1000");
        x.text(root, "DocumentCurrencyCode", CURRENCY);

        if (note) {
            var correction = receipt.correction();
            var discrepancy = x.child(root, CAC, "cac:DiscrepancyResponse");
            x.text(discrepancy, "ReferenceID", correction.correctedId());
            x.text(discrepancy, "ResponseCode", correction.reasonCode());
            x.text(discrepancy, "Description", correction.reason());
            var reference = x.child(x.child(root, CAC, "cac:BillingReference"), CAC, "cac:InvoiceDocumentReference");
            x.text(reference, "ID", correction.correctedId());
            x.text(reference, "DocumentTypeCode", correction.correctedKind().code());
        }

        signatureReference(x, root, receipt.issuer());
        supplier(x, root, receipt.issuer());
        customer(x, root, receipt);
        if (receipt.kind() == ReceiptKind.INVOICE) {
            paymentTerms(x, root, receipt.credit());
        }
        taxTotal(x, root, receipt);

        var totals = receipt.totals();
        var monetary = x.child(root, CAC, "cac:LegalMonetaryTotal");
        x.money(monetary, "LineExtensionAmount", totals.taxedCents() + totals.exemptCents() + totals.unaffectedCents());
        x.money(monetary, "TaxInclusiveAmount", totals.payableCents());
        x.money(monetary, "PayableAmount", totals.payableCents());

        for (var i = 0; i < receipt.lines().size(); i++) {
            line(x, root, note, i + 1, receipt.lines().get(i), receipt.amounts(i));
        }
        return doc;
    }

    private static final String SUMMARY_NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:SummaryDocuments-1";
    private static final String SAC = "urn:sunat:names:specification:ubl:peru:schema:xsd:SunatAggregateComponents-1";

    /** The daily summary of receipts (RC), version 1.1 of SUNAT's layout. */
    @Override
    public Document write(DailySummary summary) {
        var doc = newDocument();
        var root = doc.createElementNS(SUMMARY_NS, "SummaryDocuments");
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns", SUMMARY_NS);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:cac", CAC);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:cbc", CBC);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:ds", DS);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:ext", EXT);
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:sac", SAC);
        doc.appendChild(root);
        var x = new Xml(doc);
        var extensions = x.child(root, EXT, "ext:UBLExtensions");
        x.child(x.child(extensions, EXT, "ext:UBLExtension"), EXT, "ext:ExtensionContent");

        x.text(root, "UBLVersionID", "2.0");
        x.text(root, "CustomizationID", "1.1");
        x.text(root, "ID", summary.id());
        x.text(root, "ReferenceDate", summary.referenceDate().toString());
        x.text(root, "IssueDate", summary.issueDate().toString());
        signatureReference(x, root, summary.issuer());

        var supplier = x.child(root, CAC, "cac:AccountingSupplierParty");
        x.text(supplier, "CustomerAssignedAccountID", summary.issuer().ruc());
        x.text(supplier, "AdditionalAccountID", "6");
        x.text(x.child(x.child(supplier, CAC, "cac:Party"), CAC, "cac:PartyLegalEntity"), "RegistrationName", summary.issuer().legalName());

        var position = 0;
        for (var line : summary.lines()) {
            var element = x.child(root, SAC, "sac:SummaryDocumentsLine");
            x.text(element, "LineID", Integer.toString(++position));
            x.text(element, "DocumentTypeCode", line.kind().code());
            x.text(element, "ID", line.series() + "-" + line.number());
            var customer = x.child(element, CAC, "cac:AccountingCustomerParty");
            x.text(customer, "CustomerAssignedAccountID", line.buyerDocNumber());
            x.text(customer, "AdditionalAccountID", line.buyerDocType());
            if (line.correctedSeries() != null) {
                var reference = x.child(x.child(element, CAC, "cac:BillingReference"), CAC, "cac:InvoiceDocumentReference");
                x.text(reference, "ID", line.correctedSeries() + "-" + line.correctedNumber());
                x.text(reference, "DocumentTypeCode", line.correctedKind().code());
            }
            x.text(x.child(element, CAC, "cac:Status"), "ConditionCode", Integer.toString(line.condition()));
            var total = doc.createElementNS(SAC, "sac:TotalAmount");
            total.setTextContent(EInvoiceRules.amount(line.payableCents()));
            total.setAttribute("currencyID", CURRENCY);
            element.appendChild(total);
            payment(x, element, "01", line.taxedCents());
            payment(x, element, "02", line.exemptCents());
            payment(x, element, "03", line.unaffectedCents());
            var taxTotal = x.child(element, CAC, "cac:TaxTotal");
            x.money(taxTotal, "TaxAmount", line.taxCents());
            var subtotal = x.child(taxTotal, CAC, "cac:TaxSubtotal");
            x.money(subtotal, "TaxAmount", line.taxCents());
            var category = x.child(subtotal, CAC, "cac:TaxCategory");
            // SUNAT requires the rate on each line (error 2992 without it).
            x.text(category, "Percent", BigDecimal.valueOf(line.taxRateBasisPoints() == 0 ? 1_800 : line.taxRateBasisPoints(), 2)
                    .stripTrailingZeros().toPlainString());
            taxScheme(x, category, TaxTreatment.TAXED);
            if (line.bagTaxCents() > 0) {
                var bagTotal = x.child(element, CAC, "cac:TaxTotal");
                x.money(bagTotal, "TaxAmount", line.bagTaxCents());
                var bagSubtotal = x.child(bagTotal, CAC, "cac:TaxSubtotal");
                x.money(bagSubtotal, "TaxAmount", line.bagTaxCents());
                bagScheme(x, x.child(bagSubtotal, CAC, "cac:TaxCategory"));
            }
        }
        return doc;
    }

    /** Catalog 11: 01 taxed, 02 exempt, 03 unaffected. Only amounts that exist are written. */
    private static void payment(Xml x, Element line, String instruction, long cents) {
        if (cents <= 0) {
            return;
        }
        var payment = x.child(line, SAC, "sac:BillingPayment");
        x.money(payment, "PaidAmount", cents);
        x.text(payment, "InstructionID", instruction);
    }

    private static void signatureReference(Xml x, Element root, ReceiptDocument.Issuer issuer) {
        var signature = x.child(root, CAC, "cac:Signature");
        x.text(signature, "ID", issuer.ruc());
        var party = x.child(signature, CAC, "cac:SignatoryParty");
        x.text(x.child(party, CAC, "cac:PartyIdentification"), "ID", issuer.ruc());
        x.text(x.child(party, CAC, "cac:PartyName"), "Name", issuer.legalName());
        var attachment = x.child(signature, CAC, "cac:DigitalSignatureAttachment");
        x.text(x.child(attachment, CAC, "cac:ExternalReference"), "URI", "#" + XmlDsigSigner.SIGNATURE_ID);
    }

    /** Cash, or credit with the pending amount and its single installment (SUNAT's "Credito" and "Cuota001"). */
    private static void paymentTerms(Xml x, Element root, ReceiptDocument.Credit credit) {
        var terms = x.child(root, CAC, "cac:PaymentTerms");
        x.text(terms, "ID", "FormaPago");
        if (credit == null) {
            x.text(terms, "PaymentMeansID", "Contado");
            return;
        }
        x.text(terms, "PaymentMeansID", "Credito");
        x.money(terms, "Amount", credit.pendingCents());
        var installment = x.child(root, CAC, "cac:PaymentTerms");
        x.text(installment, "ID", "FormaPago");
        x.text(installment, "PaymentMeansID", "Cuota001");
        x.money(installment, "Amount", credit.pendingCents());
        x.text(installment, "PaymentDueDate", credit.dueDate().toString());
    }

    private static void supplier(Xml x, Element root, ReceiptDocument.Issuer issuer) {
        var party = x.child(x.child(root, CAC, "cac:AccountingSupplierParty"), CAC, "cac:Party");
        x.text(x.child(party, CAC, "cac:PartyIdentification"), "ID", issuer.ruc()).setAttribute("schemeID", "6");
        if (issuer.tradeName() != null && !issuer.tradeName().isBlank()) {
            x.text(x.child(party, CAC, "cac:PartyName"), "Name", issuer.tradeName());
        }
        var legal = x.child(party, CAC, "cac:PartyLegalEntity");
        x.text(legal, "RegistrationName", issuer.legalName());
        var address = x.child(legal, CAC, "cac:RegistrationAddress");
        x.text(address, "ID", issuer.ubigeo());
        x.text(address, "AddressTypeCode", "0000");
        x.text(x.child(address, CAC, "cac:AddressLine"), "Line", issuer.address());
        x.text(x.child(address, CAC, "cac:Country"), "IdentificationCode", "PE");
    }

    private static void customer(Xml x, Element root, ReceiptDocument receipt) {
        var buyer = receipt.buyer();
        var party = x.child(x.child(root, CAC, "cac:AccountingCustomerParty"), CAC, "cac:Party");
        x.text(x.child(party, CAC, "cac:PartyIdentification"), "ID", buyer.documentNumber()).setAttribute("schemeID", buyer.documentType().code());
        x.text(x.child(party, CAC, "cac:PartyLegalEntity"), "RegistrationName", buyer.name());
    }

    private static void taxTotal(Xml x, Element root, ReceiptDocument receipt) {
        var totals = receipt.totals();
        var taxTotal = x.child(root, CAC, "cac:TaxTotal");
        x.money(taxTotal, "TaxAmount", totals.taxCents() + totals.bagTaxCents());
        if (totals.taxedCents() > 0 || (totals.exemptCents() == 0 && totals.unaffectedCents() == 0)) {
            subtotal(x, taxTotal, TaxTreatment.TAXED, totals.taxedCents(), totals.taxCents());
        }
        if (totals.exemptCents() > 0) {
            subtotal(x, taxTotal, TaxTreatment.EXEMPT, totals.exemptCents(), 0);
        }
        if (totals.unaffectedCents() > 0) {
            subtotal(x, taxTotal, TaxTreatment.UNAFFECTED, totals.unaffectedCents(), 0);
        }
        if (totals.bagTaxCents() > 0) {
            var bags = x.child(taxTotal, CAC, "cac:TaxSubtotal");
            x.money(bags, "TaxAmount", totals.bagTaxCents());
            bagScheme(x, x.child(bags, CAC, "cac:TaxCategory"));
        }
    }

    private static void subtotal(Xml x, Element taxTotal, TaxTreatment treatment, long baseCents, long taxCents) {
        var subtotal = x.child(taxTotal, CAC, "cac:TaxSubtotal");
        x.money(subtotal, "TaxableAmount", baseCents);
        x.money(subtotal, "TaxAmount", taxCents);
        taxScheme(x, x.child(subtotal, CAC, "cac:TaxCategory"), treatment);
    }

    private static void line(Xml x, Element root, boolean note, int position, ReceiptDocument.Line line, LineAmounts amounts) {
        var element = x.child(root, CAC, note ? "cac:CreditNoteLine" : "cac:InvoiceLine");
        x.text(element, "ID", Integer.toString(position));
        x.text(element, note ? "CreditedQuantity" : "InvoicedQuantity", quantity(amounts.quantityThousandths())).setAttribute("unitCode", line.unitCode());
        x.money(element, "LineExtensionAmount", amounts.valueCents());

        var alternative = x.child(x.child(element, CAC, "cac:PricingReference"), CAC, "cac:AlternativeConditionPrice");
        x.money(alternative, "PriceAmount", amounts.unitPriceCents());
        x.text(alternative, "PriceTypeCode", "01");

        var taxTotal = x.child(element, CAC, "cac:TaxTotal");
        x.money(taxTotal, "TaxAmount", amounts.taxCents() + amounts.bagTaxCents());
        var subtotal = x.child(taxTotal, CAC, "cac:TaxSubtotal");
        x.money(subtotal, "TaxableAmount", amounts.valueCents());
        x.money(subtotal, "TaxAmount", amounts.taxCents());
        var category = x.child(subtotal, CAC, "cac:TaxCategory");
        x.text(category, "Percent", BigDecimal.valueOf(amounts.taxRateBasisPoints(), 2).stripTrailingZeros().toPlainString());
        x.text(category, "TaxExemptionReasonCode", amounts.treatment().code());
        taxScheme(x, category, amounts.treatment());
        if (amounts.bagTaxCents() > 0) {
            var bags = x.child(taxTotal, CAC, "cac:TaxSubtotal");
            x.money(bags, "TaxAmount", amounts.bagTaxCents());
            x.text(bags, "BaseUnitMeasure", quantity(amounts.quantityThousandths())).setAttribute("unitCode", line.unitCode());
            var bagCategory = x.child(bags, CAC, "cac:TaxCategory");
            x.money(bagCategory, "PerUnitAmount", amounts.bagTaxPerUnitCents());
            bagScheme(x, bagCategory);
        }

        var item = x.child(element, CAC, "cac:Item");
        x.text(item, "Description", line.description());
        if (line.code() != null && !line.code().isBlank()) {
            x.text(x.child(item, CAC, "cac:SellersItemIdentification"), "ID", line.code());
        }
        // The unit value without tax, with the precision the tax office allows, so quantity times value meets the line.
        var unitValue = BigDecimal.valueOf(amounts.valueCents(), 2).divide(BigDecimal.valueOf(amounts.quantityThousandths(), 3), 10, RoundingMode.HALF_UP).stripTrailingZeros();
        x.text(x.child(element, CAC, "cac:Price"), "PriceAmount", unitValue.scale() < 2 ? unitValue.setScale(2).toPlainString() : unitValue.toPlainString())
                .setAttribute("currencyID", CURRENCY);
    }

    private static String quantity(long thousandths) {
        return BigDecimal.valueOf(thousandths, 3).stripTrailingZeros().toPlainString();
    }

    /** Catalog 05, code 7152: the plastic bag tax. */
    private static void bagScheme(Xml x, Element category) {
        var scheme = x.child(category, CAC, "cac:TaxScheme");
        x.text(scheme, "ID", "7152");
        x.text(scheme, "Name", "ICBPER");
        x.text(scheme, "TaxTypeCode", "OTH");
    }

    private static void taxScheme(Xml x, Element category, TaxTreatment treatment) {
        var scheme = x.child(category, CAC, "cac:TaxScheme");
        x.text(scheme, "ID", treatment.taxId());
        x.text(scheme, "Name", treatment.taxName());
        x.text(scheme, "TaxTypeCode", treatment.taxTypeCode());
    }

    private static Document newDocument() {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var doc = factory.newDocumentBuilder().newDocument();
            doc.setXmlStandalone(true);
            return doc;
        } catch (ParserConfigurationException exception) {
            throw new IllegalStateException("The XML builder is not available", exception);
        }
    }

    /** Small helpers so every element is created in its namespace and every amount in the same format. */
    private record Xml(Document doc) {

        Element child(Element parent, String namespace, String qualifiedName) {
            var element = doc.createElementNS(namespace, qualifiedName);
            parent.appendChild(element);
            return element;
        }

        Element text(Element parent, String name, String value) {
            var element = child(parent, CBC, "cbc:" + name);
            element.setTextContent(value);
            return element;
        }

        void money(Element parent, String name, long cents) {
            text(parent, name, EInvoiceRules.amount(cents)).setAttribute("currencyID", CURRENCY);
        }
    }
}
