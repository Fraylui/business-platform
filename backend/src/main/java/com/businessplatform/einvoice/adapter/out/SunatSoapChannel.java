package com.businessplatform.einvoice.adapter.out;

import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * SUNAT's SOAP bill service: the zipped signed XML goes in base64 with WS-Security credentials, and the answer is a
 * zipped ApplicationResponse (the CDR), a ticket, or a SOAP fault whose code ends in the tax office's error number.
 * Addresses come from configuration, never from a user; the test environment always uses SUNAT's public test user.
 */
@Component
class SunatSoapChannel implements ElectronicReceiptChannel {

    private static final Logger LOG = LoggerFactory.getLogger(SunatSoapChannel.class);
    private static final int MAX_ANSWER_BYTES = 2 * 1024 * 1024;

    private final URI testUrl;
    private final URI productionUrl;
    private final HttpClient http;
    private final Duration timeout;

    SunatSoapChannel(
            @Value("${platform.einvoice.test-url:https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService}") String testUrl,
            @Value("${platform.einvoice.production-url:https://e-factura.sunat.gob.pe/ol-ti-itcpfegem/billService}") String productionUrl,
            @Value("${platform.einvoice.timeout:PT40S}") Duration timeout) {
        this.testUrl = URI.create(testUrl);
        this.productionUrl = URI.create(productionUrl);
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override
    public Answer sendBill(Access access, String fileName, byte[] signedXml) {
        return call(access, "sendBill", "<fileName>%s.zip</fileName><contentFile>%s</contentFile>"
                .formatted(safe(fileName), Base64.getEncoder().encodeToString(zip(fileName + ".xml", signedXml))));
    }

    @Override
    public Answer sendSummary(Access access, String fileName, byte[] signedXml) {
        return call(access, "sendSummary", "<fileName>%s.zip</fileName><contentFile>%s</contentFile>"
                .formatted(safe(fileName), Base64.getEncoder().encodeToString(zip(fileName + ".xml", signedXml))));
    }

    @Override
    public Answer status(Access access, String ticket) {
        return call(access, "getStatus", "<ticket>%s</ticket>".formatted(safe(ticket)));
    }

    private Answer call(Access access, String operation, String body) {
        var user = access.production() ? access.ruc() + access.solUser() : access.ruc() + "MODDATOS";
        var password = access.production() ? access.solPassword() : "moddatos";
        var envelope = """
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ser="http://service.sunat.gob.pe" \
                xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">\
                <soapenv:Header><wsse:Security><wsse:UsernameToken><wsse:Username>%s</wsse:Username><wsse:Password>%s</wsse:Password>\
                </wsse:UsernameToken></wsse:Security></soapenv:Header><soapenv:Body><ser:%s>%s</ser:%s></soapenv:Body></soapenv:Envelope>"""
                .formatted(escape(user), escape(password), operation, body, operation);
        var request = HttpRequest.newBuilder(access.production() ? productionUrl : testUrl)
                .timeout(timeout)
                .header("Content-Type", "text/xml; charset=utf-8")
                .header("SOAPAction", "urn:" + operation)
                .POST(HttpRequest.BodyPublishers.ofString(envelope, StandardCharsets.UTF_8))
                .build();
        var started = System.nanoTime();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes;
            try (var in = response.body()) {
                bytes = in.readNBytes(MAX_ANSWER_BYTES + 1);
            }
            if (bytes.length > MAX_ANSWER_BYTES) {
                return Answer.nothing("La respuesta de SUNAT fue demasiado grande.");
            }
            var answer = read(bytes);
            LOG.info("SUNAT {} answered {} in {} ms (status {}, production {})", operation, answer.code(),
                    (System.nanoTime() - started) / 1_000_000, response.statusCode(), access.production());
            return answer;
        } catch (IOException exception) {
            LOG.warn("SUNAT {} could not be reached: {}", operation, exception.getClass().getSimpleName());
            return Answer.nothing("No pudimos comunicarnos con SUNAT. Lo intentaremos de nuevo.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Answer.nothing("El envío se interrumpió.");
        }
    }

    /** Reads the SOAP answer: a fault, a CDR, a ticket, or a summary status with its CDR. */
    static Answer read(byte[] soap) {
        Document doc;
        try {
            doc = parse(soap);
        } catch (Exception exception) {
            return Answer.nothing("SUNAT respondió algo que no se pudo leer.");
        }
        var faultCode = text(doc, "faultcode");
        if (faultCode != null) {
            var digits = faultCode.replaceAll("^.*?(\\d+)$", "$1");
            return new Answer(digits.matches("\\d+") ? String.valueOf(Integer.parseInt(digits)) : faultCode, text(doc, "faultstring"), List.of(), null, null);
        }
        var ticket = text(doc, "ticket");
        if (ticket != null) {
            return new Answer("98", "SUNAT recibió el resumen y lo está procesando.", List.of(), null, ticket.strip());
        }
        var statusCode = text(doc, "statusCode");
        var content = fullText(doc, "applicationResponse");
        if (content == null) {
            content = fullText(doc, "content");
        }
        if (content == null) {
            return statusCode != null ? new Answer(statusCode, "SUNAT aún procesa el resumen.", List.of(), null, null)
                    : Answer.nothing("SUNAT no envió la constancia de recepción.");
        }
        byte[] cdr;
        try {
            cdr = Base64.getMimeDecoder().decode(content.strip());
        } catch (IllegalArgumentException exception) {
            return Answer.nothing("La constancia de SUNAT llegó dañada.");
        }
        return readCdr(cdr);
    }

    /** The CDR is a zip with one ApplicationResponse: its ResponseCode, Description and the remarks (Note). */
    static Answer readCdr(byte[] zipped) {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(zipped))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".xml")) {
                    var doc = parse(zip.readNBytes(MAX_ANSWER_BYTES));
                    var notes = new ArrayList<String>();
                    var nodes = doc.getElementsByTagNameNS("*", "Note");
                    for (var i = 0; i < nodes.getLength() && i < 20; i++) {
                        notes.add(nodes.item(i).getTextContent().strip());
                    }
                    var code = text(doc, "ResponseCode");
                    return new Answer(code == null ? null : String.valueOf(Integer.parseInt(code.strip())), text(doc, "Description"), List.copyOf(notes), zipped, null);
                }
            }
        } catch (Exception exception) {
            LOG.warn("A SUNAT reception constancy could not be read: {}", exception.toString());
            return Answer.nothing("No pudimos leer la constancia de SUNAT.");
        }
        return Answer.nothing("La constancia de SUNAT llegó vacía.");
    }

    private static Document parse(byte[] xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    /** Messages are kept short; a document in base64 is read whole. */
    private static String text(Document doc, String localName) {
        var value = fullText(doc, localName);
        return value == null ? null : value.length() > 1000 ? value.substring(0, 1000) : value;
    }

    private static String fullText(Document doc, String localName) {
        var nodes = doc.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) {
            nodes = doc.getElementsByTagName(localName);
        }
        if (nodes.getLength() == 0) {
            return null;
        }
        return ((Element) nodes.item(0)).getTextContent();
    }

    static byte[] zip(String entryName, byte[] content) {
        try {
            var out = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry(entryName));
                zip.write(content);
                zip.closeEntry();
            }
            return out.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("The receipt could not be zipped", exception);
        }
    }

    /** File names and tickets are built by the platform, but are still checked before they go into the envelope. */
    private static String safe(String value) {
        if (value == null || !value.matches("[A-Za-z0-9-]{1,60}")) {
            throw new IllegalArgumentException("Unexpected file name or ticket");
        }
        return value;
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }
}
