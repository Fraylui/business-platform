package com.businessplatform.einvoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.einvoice.ElectronicReceipts.Buyer;
import com.businessplatform.einvoice.ElectronicReceipts.IssueRequest;
import com.businessplatform.einvoice.ElectronicReceipts.Kind;
import com.businessplatform.einvoice.ElectronicReceipts.Line;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

/** After the sale: invoices one by one, receipts in daily summaries, retries, and the daily review. */
class EInvoiceDispatchTests extends EInvoiceTestSupport {

    @Test
    void invoicesReachTheTaxOfficeAndWhatGetsNoAnswerIsRetried() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var accepted = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var rejected = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var boleta = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());
        var sunat = FakeSunat.strict();
        var told = new CopyOnWriteArrayList<String>();
        var dispatcher = dispatcher(sunat, told);

        sunat.bills.add(Answer.nothing("timeout"));
        sunat.bills.add(Answer.nothing("timeout"));
        assertThat(dispatcher.send(businessId)).isZero();
        assertThat(sunat.billsSent).containsExactly("20100070970-01-F001-1", "20100070970-01-F001-2");
        assertThat(store.find(businessId, accepted.id()).orElseThrow().status()).isEqualTo("SIGNED");
        // Nothing is due again until its wait is over, and the receipt never goes alone.
        assertThat(dispatcher.send(businessId)).isZero();
        assertThat(sunat.billsSent).hasSize(2);

        dueNow(businessId, "einvoice_receipt");
        sunat.bills.add(FakeSunat.answer("0", "La Factura numero F001-1, ha sido aceptada"));
        sunat.bills.add(FakeSunat.answer("2800", "El tipo de documento no es válido"));
        assertThat(dispatcher.send(businessId)).isEqualTo(2);

        var done = store.find(businessId, accepted.id()).orElseThrow();
        assertThat(done.status()).isEqualTo("ACCEPTED");
        assertThat(done.responseCode()).isEqualTo("0");
        var refused = store.find(businessId, rejected.id()).orElseThrow();
        assertThat(refused.status()).isEqualTo("REJECTED");
        assertThat(refused.responseNote()).contains("documento");
        assertThat(told).containsExactly("SUNAT rechazó F001-2");
        assertThat(store.find(businessId, boleta.id()).orElseThrow().status()).isEqualTo("SIGNED");
        // The receipt still waits for its summary, so the business stays on the list of pending work.
        assertThat(store.businessesWithPendingWork()).contains(businessId);
    }

    @Test
    void theSignedXmlAndSunatsConstancyCanBeDownloaded() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var invoice = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var boleta = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());
        var sunat = FakeSunat.strict();
        sunat.bills.add(FakeSunat.answer("0", "aceptada"));
        dispatcher(sunat, new CopyOnWriteArrayList<>()).send(businessId);
        var base = "/api/v1/businesses/{id}/einvoice/receipts/{receipt}/";

        var xml = mvc.perform(get(base + "xml", businessId, invoice.id()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", Matchers.containsString("20100070970-01-F001-1.xml")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(xml).contains("<cbc:ID>F001-1</cbc:ID>").contains("SignatureValue");
        mvc.perform(get(base + "constancy", businessId, invoice.id()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", Matchers.containsString("R-20100070970-01-F001-1.zip")));
        mvc.perform(get(base + "constancy", businessId, boleta.id()).cookie(owner.session()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NO_CONSTANCY_YET"));
        mvc.perform(get(base + "xml", businessId, UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void remarksAndDuplicatesAreAcceptedAndARefusedSummaryGivesItsReceiptsBack() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var observed = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var duplicate = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var boleta = issueOn(businessId, request(Kind.RECEIPT, branch, Buyer.anonymous()), yesterday());
        var sunat = FakeSunat.strict();
        var told = new CopyOnWriteArrayList<String>();
        var dispatcher = dispatcher(sunat, told);
        sunat.bills.add(FakeSunat.answer("4252", "Aceptada", "4252 - observación"));
        sunat.bills.add(FakeSunat.answer("1033", "Registrado previamente"));
        sunat.summaries.add(Answer.nothing("SUNAT no responde"));

        dispatcher.send(businessId);
        assertThat(store.find(businessId, observed.id()).orElseThrow().status()).isEqualTo("OBSERVED");
        assertThat(store.find(businessId, observed.id()).orElseThrow().responseNote()).contains("observación");
        assertThat(store.find(businessId, duplicate.id()).orElseThrow().status()).isEqualTo("ACCEPTED");
        assertThat(store.find(businessId, boleta.id()).orElseThrow().status()).isEqualTo("IN_SUMMARY");

        // The summary got no answer; on the next try SUNAT refuses it, and its receipt goes back to wait.
        dueNow(businessId, "einvoice_batch");
        sunat.summaries.add(FakeSunat.answer("2072", "Formato del resumen inválido"));
        dispatcher.send(businessId);
        assertThat(store.find(businessId, boleta.id()).orElseThrow().status()).isEqualTo("SIGNED");
        assertThat(told).contains("SUNAT rechazó un resumen de boletas");
    }

    @Test
    void receiptsOfClosedDaysGoInADailySummaryAndTheirNotesFollowOnceAccepted() throws Exception {
        var owner = readyBusiness("NRUS");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var first = issueOn(businessId, request(Kind.RECEIPT, branch, Buyer.anonymous()), yesterday());
        var second = issueOn(businessId, request(Kind.RECEIPT, branch, new Buyer("DNI", "46779354", "Rosa Quispe")), yesterday());
        var today = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());
        var sunat = FakeSunat.strict();
        var dispatcher = dispatcher(sunat, new CopyOnWriteArrayList<>());
        sunat.summaries.add(FakeSunat.ticket("T-1"));

        dispatcher.send(businessId);
        assertThat(sunat.summariesSent).hasSize(1);
        var todayText = LocalDate.now(clock.withZone(ZoneId.of("America/Lima"))).toString().replace("-", "");
        assertThat(sunat.summariesSent.getFirst()).startsWith("10467793549-RC-" + todayText + "-1 ")
                .contains("<cbc:ID>" + first.code() + "</cbc:ID>").contains("<cbc:ID>" + second.code() + "</cbc:ID>")
                .doesNotContain("<cbc:ID>" + today.code() + "</cbc:ID>")
                .contains("<cbc:CustomerAssignedAccountID>46779354</cbc:CustomerAssignedAccountID>");
        assertThat(store.find(businessId, first.id()).orElseThrow().status()).isEqualTo("IN_SUMMARY");

        // A credit note for a receipt still in a summary waits for the receipt to be accepted.
        var note = issueOn(businessId, creditNote(branch, first.id()), yesterday());
        assertThat(note.code()).isEqualTo("BC01-1");

        sunat.statuses.add(FakeSunat.stillProcessing());
        dueNow(businessId, "einvoice_batch");
        dispatcher.send(businessId);
        assertThat(store.find(businessId, first.id()).orElseThrow().status()).isEqualTo("IN_SUMMARY");

        sunat.statuses.add(FakeSunat.answer("0", "El Resumen diario ha sido aceptado"));
        dueNow(businessId, "einvoice_batch");
        dispatcher.send(businessId);
        assertThat(store.find(businessId, first.id()).orElseThrow().status()).isEqualTo("ACCEPTED");
        assertThat(store.find(businessId, second.id()).orElseThrow().status()).isEqualTo("ACCEPTED");
        assertThat(store.find(businessId, today.id()).orElseThrow().status()).isEqualTo("SIGNED");

        // Once the receipt is accepted, the note goes in a summary of its own that names the receipt it corrects.
        sunat.summaries.add(FakeSunat.ticket("T-2"));
        dispatcher.send(businessId);
        assertThat(sunat.summariesSent).hasSize(2);
        assertThat(sunat.summariesSent.get(1)).startsWith("10467793549-RC-" + todayText + "-2 ").contains("<cbc:ID>BC01-1</cbc:ID>")
                .contains("<cac:InvoiceDocumentReference><cbc:ID>" + first.code() + "</cbc:ID>");
    }

    @Test
    void theDailyReviewWarnsOnceAndClosesNotesThatCanNeverGo() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var threeDaysAgo = clock.instant().minus(Duration.ofDays(3));
        var receipt = issueOn(businessId, request(Kind.RECEIPT, branch, Buyer.anonymous()), threeDaysAgo);
        var note = issueOn(businessId, creditNote(branch, receipt.id()), null);
        issueOn(businessId, request(Kind.INVOICE, branch, new Buyer("RUC", "10467793549", "Juan Pérez")), threeDaysAgo);
        tenancy.open(businessId).jdbc().update("UPDATE einvoice_receipt SET status = 'REJECTED' WHERE id = ?", receipt.id());
        var told = new CopyOnWriteArrayList<String>();
        var dispatcher = dispatcher(FakeSunat.silent(), told);

        dispatcher.send(businessId);
        assertThat(store.find(businessId, note.id()).orElseThrow().status()).isEqualTo("REJECTED");
        assertThat(told).contains("1 nota(s) de crédito no se enviaron").anyMatch(title -> title.contains("vencen su plazo"));
        var once = told.size();
        dispatcher.send(businessId);
        assertThat(told).hasSize(once);
    }

    private Instant yesterday() {
        return clock.instant().minus(Duration.ofDays(1));
    }

    private ElectronicReceipts.IssuedReceipt issueOn(UUID businessId, IssueRequest request, Instant at) {
        return store.inTransaction(businessId, () -> receipts.issue(businessId, at == null ? request : withTime(request, at)));
    }

    private static IssueRequest creditNote(UUID branch, UUID corrects) {
        return new IssueRequest(Kind.CREDIT_NOTE, "RETURN", UUID.randomUUID(), branch, UUID.randomUUID(), null, null,
                List.of(new Line(UUID.randomUUID(), "Arroz", 1_000, 1_000, 1_000)), corrects, "07", null);
    }

    /** Makes waiting rows due now, whatever the clock of the test says. */
    private void dueNow(UUID businessId, String table) {
        tenancy.open(businessId).jdbc().update("UPDATE " + table + " SET next_attempt_at = '-infinity'");
    }
}
