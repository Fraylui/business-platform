package com.businessplatform.einvoice.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Access;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The real SOAP adapter against a local server that answers the way SUNAT does. */
class SunatSoapChannelTests {

    private HttpServer server;
    private final AtomicReference<String> answer = new AtomicReference<>();
    private final AtomicReference<String> received = new AtomicReference<>();
    private final AtomicReference<String> soapAction = new AtomicReference<>();
    private final AtomicReference<Integer> httpStatus = new AtomicReference<>(200);
    private SunatSoapChannel channel;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/billService", exchange -> {
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            soapAction.set(exchange.getRequestHeaders().getFirst("SOAPAction"));
            var body = answer.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(httpStatus.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        var url = "http://127.0.0.1:%d/billService".formatted(server.getAddress().getPort());
        channel = new SunatSoapChannel(url, url, Duration.ofSeconds(5));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsTheZippedReceiptAndReadsTheAcceptance() throws Exception {
        answer.set(envelope("<br:sendBillResponse xmlns:br=\"http://service.sunat.gob.pe\"><applicationResponse>%s</applicationResponse></br:sendBillResponse>"
                .formatted(Base64.getEncoder().encodeToString(cdr("0", "La Factura numero F001-1, ha sido aceptada", "")))));

        var result = channel.sendBill(new Access(false, "20100070970", null, null), "20100070970-01-F001-1", "<Invoice/>".getBytes(StandardCharsets.UTF_8));

        assertThat(result.code()).isEqualTo("0");
        assertThat(result.description()).contains("aceptada");
        assertThat(result.cdr()).isNotEmpty();
        assertThat(soapAction.get()).isEqualTo("urn:sendBill");
        // The test environment always signs in with SUNAT's public test user, whatever the business saved.
        assertThat(received.get()).contains("<wsse:Username>20100070970MODDATOS</wsse:Username>").contains("<fileName>20100070970-01-F001-1.zip</fileName>");
        var content = received.get().replaceAll("(?s).*<contentFile>(.*)</contentFile>.*", "$1");
        try (var zip = new ZipInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(content)))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo("20100070970-01-F001-1.xml");
            assertThat(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("<Invoice/>");
        }
    }

    @Test
    void readsAConstancyLongerThanAMessage() {
        // A real CDR is several kilobytes in base64; only messages are shortened, never the document.
        var remarks = "x".repeat(4_000);
        answer.set(envelope("<applicationResponse>%s</applicationResponse>".formatted(Base64.getEncoder().encodeToString(cdr("0", "aceptada", remarks)))));

        var result = channel.sendBill(new Access(false, "20100070970", null, null), "20100070970-01-F001-9", "<x/>".getBytes(StandardCharsets.UTF_8));

        assertThat(result.code()).isEqualTo("0");
    }

    @Test
    void productionUsesTheBusinessSolUserWithItsPasswordEscaped() {
        answer.set(envelope("<ticket>202600000001</ticket>"));

        var result = channel.sendSummary(new Access(true, "20100070970", "FACTURA1", "a<b&c"), "20100070970-RC-20261123-1", "<x/>".getBytes(StandardCharsets.UTF_8));

        assertThat(result.ticket()).isEqualTo("202600000001");
        assertThat(received.get()).contains("<wsse:Username>20100070970FACTURA1</wsse:Username>").contains("<wsse:Password>a&lt;b&amp;c</wsse:Password>");
    }

    @Test
    void readsTheErrorNumberOutOfAFault() {
        httpStatus.set(500);
        answer.set(envelope("<soap-env:Fault xmlns:soap-env=\"http://schemas.xmlsoap.org/soap/envelope/\"><faultcode>soap-env:Client.2800</faultcode>"
                + "<faultstring>El dato ingresado en el tipo de documento de identidad del receptor no esta permitido.</faultstring></soap-env:Fault>"));

        var result = channel.sendBill(new Access(false, "20100070970", null, null), "20100070970-01-F001-2", "<x/>".getBytes(StandardCharsets.UTF_8));

        assertThat(result.code()).isEqualTo("2800");
        assertThat(result.description()).contains("documento de identidad");
    }

    @Test
    void aSummaryStillInProcessAndOneWithItsCdr() {
        answer.set(envelope("<status><statusCode>98</statusCode></status>"));
        assertThat(channel.status(new Access(false, "20100070970", null, null), "202600000001").code()).isEqualTo("98");

        answer.set(envelope("<status><statusCode>0</statusCode><content>%s</content></status>"
                .formatted(Base64.getEncoder().encodeToString(cdr("0", "El Resumen diario RC-20261123-1, ha sido aceptado", "4000 nota")))));
        var done = channel.status(new Access(false, "20100070970", null, null), "202600000001");
        assertThat(done.code()).isEqualTo("0");
        assertThat(done.notes()).containsExactly("4000 nota");
    }

    @Test
    void nothingUsefulMeansNobodyKnowsYet() {
        answer.set("<html>Service Unavailable</html");
        assertThat(channel.sendBill(new Access(false, "20100070970", null, null), "20100070970-01-F001-3", new byte[] {1}).code()).isNull();

        var closed = new SunatSoapChannel("http://127.0.0.1:9/billService", "http://127.0.0.1:9/billService", Duration.ofSeconds(2));
        assertThat(closed.sendBill(new Access(false, "20100070970", null, null), "20100070970-01-F001-4", new byte[] {1}).code()).isNull();
    }

    @Test
    void refusesAnswersThatTryToReadLocalFiles() {
        answer.set("<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>");
        assertThat(channel.sendBill(new Access(false, "20100070970", null, null), "20100070970-01-F001-5", new byte[] {1}).code()).isNull();
    }

    private static String envelope(String body) {
        return "<soap-env:Envelope xmlns:soap-env=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap-env:Body>" + body + "</soap-env:Body></soap-env:Envelope>";
    }

    private static byte[] cdr(String code, String description, String note) {
        var xml = """
                <ar:ApplicationResponse xmlns:ar="urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2"
                  xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                  xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                  %s<cac:DocumentResponse><cac:Response><cbc:ResponseCode>%s</cbc:ResponseCode><cbc:Description>%s</cbc:Description></cac:Response></cac:DocumentResponse>
                </ar:ApplicationResponse>""".formatted(note.isEmpty() ? "" : "<cbc:Note>" + note + "</cbc:Note>", code, description);
        return SunatSoapChannel.zip("R-x.xml", xml.getBytes(StandardCharsets.UTF_8));
    }
}
