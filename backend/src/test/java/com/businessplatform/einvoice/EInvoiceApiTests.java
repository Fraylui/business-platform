package com.businessplatform.einvoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.ElectronicReceipts.Buyer;
import com.businessplatform.einvoice.ElectronicReceipts.IssueRequest;
import com.businessplatform.einvoice.ElectronicReceipts.Kind;
import com.businessplatform.einvoice.ElectronicReceipts.Line;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.tenancy.TenancyService;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

class EInvoiceApiTests extends PlatformIntegrationTest {

    @Autowired
    ElectronicReceipts receipts;

    @Autowired
    EInvoiceStore store;

    @Autowired
    TenancyService tenancy;

    @Test
    void theRegimeIsInternalControlButIssuingNeedsTheExtra() throws Exception {
        var owner = registerBusiness();
        var branch = branch(owner);
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session())
                        .content(profile("NRUS", "10467793549")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraEnabled").value(false))
                .andExpect(jsonPath("$.profile.regime").value("NRUS"))
                .andExpect(jsonPath("$.ready").value(false));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                        .content(certificate("prueba123")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/availability", owner.businessId(), branch).cookie(owner.session()))
                .andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session())
                        .content(profile("GENERAL", "20100070971")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_RUC"));
    }

    @Test
    void aReadyBusinessIssuesNumberedSignedReceiptsThatNeverChange() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));

        mvc.perform(get("/api/v1/businesses/{id}/einvoice/setup", businessId).cookie(owner.session()))
                .andExpect(jsonPath("$.ready").value(true))
                .andExpect(jsonPath("$.credential.solUser").value("FACTURA1"))
                .andExpect(jsonPath("$.credential.solSaved").value(true))
                .andExpect(jsonPath("$.credential.certificateValidUntil").exists())
                .andExpect(jsonPath("$.series[?(@.series == 'B001')]").exists())
                .andExpect(jsonPath("$.series[?(@.series == 'FC01')]").exists());
        var setup = mvc.perform(get("/api/v1/businesses/{id}/einvoice/setup", businessId).cookie(owner.session())).andReturn().getResponse().getContentAsString();
        assertThat(setup).doesNotContain("prueba123").doesNotContain("clave-sol").doesNotContainIgnoringCase("sealed");
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/availability", businessId, branch).cookie(owner.session()))
                .andExpect(jsonPath("$.receipt").value(true))
                .andExpect(jsonPath("$.invoice").value(true));

        var first = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());
        var second = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());
        assertThat(first.code()).isEqualTo("B001-1");
        assertThat(second.code()).isEqualTo("B001-2");
        assertThat(first.taxCents()).isEqualTo(305);
        assertThat(first.qr()).startsWith("20100070970|03|B001|1|3.05|20.00|").endsWith(first.digest() + "|");
        assertThat(first.status()).isEqualTo("SIGNED");

        // A sale that is rolled back gives its number back.
        assertThatThrownBy(() -> store.inTransaction(businessId, () -> {
            receipts.issue(businessId, request(Kind.RECEIPT, branch, Buyer.anonymous()));
            throw new IllegalStateException("the sale failed");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous()).code()).isEqualTo("B001-3");

        assertThatThrownBy(() -> issue(businessId, branch, Kind.INVOICE, new Buyer("DNI", "46779354", "Rosa Quispe")))
                .isInstanceOf(DomainException.class).extracting("code").isEqualTo("INVOICE_NEEDS_RUC");
        var invoice = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        assertThat(invoice.code()).isEqualTo("F001-1");

        var note = store.inTransaction(businessId, () -> receipts.issue(businessId, new IssueRequest(Kind.CREDIT_NOTE, "RETURN", UUID.randomUUID(), branch,
                owner.businessId(), null, null, List.of(new Line(UUID.randomUUID(), "Arroz", 1_000, 1_000, 1_000)), invoice.id(), "07", null)));
        assertThat(note.code()).isEqualTo("FC01-1");
        assertThat(note.buyer().documentNumber()).isEqualTo("10467793549");

        var jdbc = tenancy.open(businessId).jdbc();
        assertThatThrownBy(() -> jdbc.update("UPDATE einvoice_receipt SET signed_xml = '\\x00' WHERE id = ?", first.id()))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM einvoice_receipt WHERE id = ?", first.id()))
                .isInstanceOf(DataAccessException.class);
        jdbc.update("UPDATE einvoice_receipt SET status = 'ACCEPTED' WHERE id = ?", first.id());
        assertThatThrownBy(() -> jdbc.update("UPDATE einvoice_receipt SET status = 'SIGNED' WHERE id = ?", first.id()))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void twoCountersNeverTakeTheSameNumber() throws Exception {
        var owner = readyBusiness("RMT");
        var branch = UUID.fromString(branch(owner));
        var pool = Executors.newFixedThreadPool(4);
        try {
            Callable<String> task = () -> issue(owner.businessId(), branch, Kind.RECEIPT, Buyer.anonymous()).code();
            var codes = pool.invokeAll(List.of(task, task, task, task, task, task, task, task)).stream().map(future -> {
                try {
                    return future.get();
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            }).toList();
            assertThat(codes).doesNotHaveDuplicates().hasSize(8)
                    .containsExactlyInAnyOrder("B001-1", "B001-2", "B001-3", "B001-4", "B001-5", "B001-6", "B001-7", "B001-8");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void theNuevoRusNeverIssuesInvoices() throws Exception {
        var owner = readyBusiness("NRUS");
        var branch = UUID.fromString(branch(owner));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/availability", owner.businessId(), branch).cookie(owner.session()))
                .andExpect(jsonPath("$.receipt").value(true))
                .andExpect(jsonPath("$.invoice").value(false));
        assertThatThrownBy(() -> issue(owner.businessId(), branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez")))
                .isInstanceOf(DomainException.class).extracting("code").isEqualTo("REGIME_FORBIDS");
        assertThat(issue(owner.businessId(), branch, Kind.RECEIPT, Buyer.anonymous()).code()).isEqualTo("B001-1");
    }

    @Test
    void aSaleAsksForItsReceiptAndGetsItSignedInTheSameAnswer() throws Exception {
        var owner = readyBusiness("GENERAL");
        var line = serviceLine(owner, "Corte de cabello", 2_000);

        var sold = sale(owner, line, "{\"kind\":\"INVOICE\",\"buyer\":{\"documentType\":\"RUC\",\"documentNumber\":\"10467793549\",\"name\":\"Juan Pérez\"}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.series").value("F001"))
                .andExpect(jsonPath("$.receipt.number").value(1))
                .andExpect(jsonPath("$.receipt.taxCents").value(305))
                .andExpect(jsonPath("$.receipt.buyer.name").value("Juan Pérez"))
                .andExpect(jsonPath("$.receipt.qr").value(org.hamcrest.Matchers.startsWith("20100070970|01|F001|1|3.05|20.00|")))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/businesses/{id}/sales/{sale}", owner.businessId(), com.jayway.jsonpath.JsonPath.<String>read(sold, "$.id")).cookie(owner.session()))
                .andExpect(jsonPath("$.receipt.series").value("F001"));

        // Without a buyer, a receipt of up to S/ 700 goes to "Cliente varios"; a plain sale still gives only the ticket.
        sale(owner, line, "{\"kind\":\"RECEIPT\"}").andExpect(jsonPath("$.receipt.series").value("B001"));
        sale(owner, line, null).andExpect(status().isCreated()).andExpect(jsonPath("$.receipt").doesNotExist());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/receipts", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].series").value("F001"))
                .andExpect(jsonPath("$[1].buyerName").value("Juan Pérez"))
                .andExpect(jsonPath("$[1].status").value("SIGNED"));
    }

    @Test
    void aReceiptThatCannotBeIssuedStopsTheSaleWholly() throws Exception {
        var owner = registerBusiness();
        var line = serviceLine(owner, "Corte de cabello", 2_000);
        sale(owner, line, "{\"kind\":\"RECEIPT\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        enableExtra(owner);
        sale(owner, line, "{\"kind\":\"RECEIPT\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EINVOICE_NOT_READY"));
        assertThat(tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT count(*) FROM sale", Long.class)).isZero();
    }

    private String serviceLine(Owner owner, String name, int priceCents) throws Exception {
        var created = mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"SERVICE","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = com.jayway.jsonpath.JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":%d}"
                .formatted(id, com.jayway.jsonpath.JsonPath.<String>read(detail, "$.presentations[0].id"), priceCents);
    }

    private org.springframework.test.web.servlet.ResultActions sale(Owner owner, String line, String receipt) throws Exception {
        var body = "{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[%s]%s}"
                .formatted(branch(owner), line, receipt == null ? "" : ",\"receipt\":" + receipt);
        return mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    @Test
    void invoicesReachTheTaxOfficeAndWhatGetsNoAnswerIsRetried() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var accepted = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var rejected = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var boleta = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());

        var answers = new java.util.concurrent.ConcurrentLinkedDeque<com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer>();
        var sent = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var told = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var channel = new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel() {
            public Answer sendBill(Access access, String fileName, byte[] xml) {
                sent.add(fileName);
                return answers.removeFirst();
            }

            public Answer sendSummary(Access access, String fileName, byte[] xml) {
                throw new AssertionError("receipts go in the daily summary, not here");
            }

            public Answer status(Access access, String ticket) {
                throw new AssertionError();
            }
        };
        var dispatcher = new com.businessplatform.einvoice.application.ReceiptDispatcher(store, channel, sealer, (id, title, body, url) -> told.add(title), clock, false, writer, signing);

        answers.add(com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer.nothing("timeout"));
        answers.add(com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer.nothing("timeout"));
        assertThat(dispatcher.send(businessId)).isZero();
        assertThat(sent).containsExactly("20100070970-01-F001-1", "20100070970-01-F001-2");
        assertThat(store.find(businessId, accepted.id()).orElseThrow().status()).isEqualTo("SIGNED");
        // Nothing is due again until its wait is over, and the receipt never goes alone.
        assertThat(dispatcher.send(businessId)).isZero();
        assertThat(sent).hasSize(2);

        tenancy.open(businessId).jdbc().update("UPDATE einvoice_receipt SET next_attempt_at = '-infinity' WHERE kind = 'INVOICE'");
        answers.add(new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer("0", "La Factura numero F001-1, ha sido aceptada", List.of(), new byte[] {1, 2}, null));
        answers.add(new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer("2800", "El tipo de documento no es válido", List.of(), null, null));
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
    void receiptsOfClosedDaysGoInADailySummaryAndTheirNotesFollowOnceAccepted() throws Exception {
        var owner = readyBusiness("NRUS");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var yesterday = clock.instant().minus(java.time.Duration.ofDays(1));
        var first = store.inTransaction(businessId, () -> receipts.issue(businessId, withTime(request(Kind.RECEIPT, branch, Buyer.anonymous()), yesterday)));
        var second = store.inTransaction(businessId, () -> receipts.issue(businessId, withTime(request(Kind.RECEIPT, branch, new Buyer("DNI", "46779354", "Rosa Quispe")), yesterday)));
        var today = issue(businessId, branch, Kind.RECEIPT, Buyer.anonymous());

        var summaries = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var statuses = new java.util.concurrent.ConcurrentLinkedDeque<String>();
        var channel = new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel() {
            public Answer sendBill(Access access, String fileName, byte[] xml) {
                throw new AssertionError("receipts never go one by one");
            }

            public Answer sendSummary(Access access, String fileName, byte[] xml) {
                summaries.add(fileName + " " + new String(xml, java.nio.charset.StandardCharsets.UTF_8));
                return new Answer("98", "procesando", List.of(), null, "T-" + summaries.size());
            }

            public Answer status(Access access, String ticket) {
                var code = statuses.removeFirst();
                return new Answer(code, "98".equals(code) ? "procesando" : "El Resumen diario ha sido aceptado", List.of(), "98".equals(code) ? null : new byte[] {1}, null);
            }
        };
        var dispatcher = new com.businessplatform.einvoice.application.ReceiptDispatcher(store, channel, sealer, (id, title, body, url) -> { }, clock, false, writer, signing);

        dispatcher.send(businessId);
        assertThat(summaries).hasSize(1);
        var todayText = java.time.LocalDate.now(clock.withZone(java.time.ZoneId.of("America/Lima"))).toString().replace("-", "");
        assertThat(summaries.getFirst()).startsWith("10467793549-RC-" + todayText + "-1 ")
                .contains("<cbc:ID>" + first.code() + "</cbc:ID>").contains("<cbc:ID>" + second.code() + "</cbc:ID>")
                .doesNotContain("<cbc:ID>" + today.code() + "</cbc:ID>")
                .contains("<cbc:CustomerAssignedAccountID>46779354</cbc:CustomerAssignedAccountID>");
        assertThat(store.find(businessId, first.id()).orElseThrow().status()).isEqualTo("IN_SUMMARY");

        // A credit note for a receipt still in a summary waits for the receipt to be accepted.
        var note = store.inTransaction(businessId, () -> receipts.issue(businessId, new IssueRequest(Kind.CREDIT_NOTE, "RETURN", UUID.randomUUID(), branch,
                businessId, yesterday, null, List.of(new Line(UUID.randomUUID(), "Arroz", 1_000, 1_000, 1_000)), first.id(), "07", null)));
        assertThat(note.code()).isEqualTo("BC01-1");

        var jdbc = tenancy.open(businessId).jdbc();
        statuses.add("98");
        jdbc.update("UPDATE einvoice_batch SET next_attempt_at = '-infinity'");
        dispatcher.send(businessId);
        assertThat(store.find(businessId, first.id()).orElseThrow().status()).isEqualTo("IN_SUMMARY");

        statuses.add("0");
        jdbc.update("UPDATE einvoice_batch SET next_attempt_at = '-infinity'");
        dispatcher.send(businessId);
        assertThat(store.find(businessId, first.id()).orElseThrow().status()).isEqualTo("ACCEPTED");
        assertThat(store.find(businessId, second.id()).orElseThrow().status()).isEqualTo("ACCEPTED");
        assertThat(store.find(businessId, today.id()).orElseThrow().status()).isEqualTo("SIGNED");

        // Now the note can go, in a summary of its own that names the receipt it corrects.
        dispatcher.send(businessId);
        assertThat(summaries).hasSize(2);
        assertThat(summaries.get(1)).startsWith("10467793549-RC-" + todayText + "-2 ").contains("<cbc:ID>BC01-1</cbc:ID>")
                .contains("<cac:InvoiceDocumentReference><cbc:ID>" + first.code() + "</cbc:ID>");
    }

    @Test
    void aReturnOfASaleWithAnInvoiceIssuesItsCreditNote() throws Exception {
        var owner = readyBusiness("GENERAL");
        var line = serviceLine(owner, "Corte de cabello", 2_000);
        var sold = sale(owner, line, "{\"kind\":\"INVOICE\",\"buyer\":{\"documentType\":\"RUC\",\"documentNumber\":\"10467793549\",\"name\":\"Juan Pérez\"}}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var saleId = com.jayway.jsonpath.JsonPath.<String>read(sold, "$.id");
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales/{sale}/void", owner.businessId(), saleId), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"El cliente se arrepintió\"}"))
                .andExpect(status().is2xxSuccessful());
        var notes = tenancy.open(owner.businessId()).jdbc().queryForList(
                "SELECT series || '-' || number FROM einvoice_receipt WHERE kind = 'CREDIT_NOTE'", String.class);
        assertThat(notes).containsExactly("FC01-1");
    }

    @Test
    void theDailyReviewWarnsOnceAndClosesNotesThatCanNeverGo() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var threeDaysAgo = clock.instant().minus(java.time.Duration.ofDays(3));
        var receipt = store.inTransaction(businessId, () -> receipts.issue(businessId, withTime(request(Kind.RECEIPT, branch, Buyer.anonymous()), threeDaysAgo)));
        var note = store.inTransaction(businessId, () -> receipts.issue(businessId, new IssueRequest(Kind.CREDIT_NOTE, "RETURN", UUID.randomUUID(), branch,
                businessId, null, null, List.of(new Line(UUID.randomUUID(), "Arroz", 1_000, 1_000, 1_000)), receipt.id(), "07", null)));
        store.inTransaction(businessId, () -> receipts.issue(businessId, withTime(request(Kind.INVOICE, branch, new Buyer("RUC", "10467793549", "Juan Pérez")), threeDaysAgo)));
        tenancy.open(businessId).jdbc().update("UPDATE einvoice_receipt SET status = 'REJECTED' WHERE id = ?", receipt.id());

        var told = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var silent = new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel() {
            public Answer sendBill(Access access, String fileName, byte[] xml) {
                return Answer.nothing("SUNAT no responde");
            }

            public Answer sendSummary(Access access, String fileName, byte[] xml) {
                return Answer.nothing("SUNAT no responde");
            }

            public Answer status(Access access, String ticket) {
                return Answer.nothing("SUNAT no responde");
            }
        };
        var dispatcher = new com.businessplatform.einvoice.application.ReceiptDispatcher(store, silent, sealer, (id, title, body, url) -> told.add(title), clock, false, writer, signing);

        dispatcher.send(businessId);
        assertThat(store.find(businessId, note.id()).orElseThrow().status()).isEqualTo("REJECTED");
        assertThat(told).contains("1 nota(s) de crédito no se enviaron").anyMatch(title -> title.contains("vencen su plazo"));
        var once = told.size();
        dispatcher.send(businessId);
        assertThat(told).hasSize(once);
    }

    @Test
    void aRestaurantChargesItsReducedRateAndBagsCarryTheirTax() throws Exception {
        var owner = readyBusiness("RMT");
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session())
                        .content(profile("RMT", "20100070970").replace("\"RECEIPT\"}", "\"RECEIPT\",\"igvPlan\":\"MYPE_REDUCED\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.igvPlan").value("MYPE_REDUCED"));
        var menu = serviceLine(owner, "Menú del día", 2_000);
        sale(owner, menu, "{\"kind\":\"RECEIPT\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.taxCents").value(190));

        var created = mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Bolsa","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":60}]}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var bagId = com.jayway.jsonpath.JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), bagId), owner.session())
                        .content("{\"treatment\":\"EXEMPT\",\"plasticBag\":true}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), bagId), owner.session())
                        .content("{\"treatment\":\"TAXED\",\"rateBasisPoints\":1800,\"plasticBag\":true}"))
                .andExpect(status().isOk());
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), bagId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var bagLine = "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":2000,\"seenPriceCents\":60}"
                .formatted(bagId, com.jayway.jsonpath.JsonPath.<String>read(detail, "$.presentations[0].id"));
        sale(owner, bagLine, "{\"kind\":\"RECEIPT\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.bagTaxCents").value(100))
                .andExpect(jsonPath("$.receipt.taxCents").value(3))
                .andExpect(jsonPath("$.receipt.payableCents").value(120));
    }

    @Test
    void everyWrongSettingIsExplainedAndNothingIsSaved() throws Exception {
        var owner = registerBusiness();
        var id = owner.businessId();
        var url = "/api/v1/businesses/{id}/einvoice/profile";
        var post = (java.util.function.Function<String, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>) path ->
                signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path, id), owner.session());
        mvc.perform(signed(put(url, id), owner.session()).content(profile("NONE", "20100070970")))
                .andExpect(jsonPath("$.code").value("REGIME_REQUIRED"));
        mvc.perform(signed(put(url, id), owner.session()).content(profile("RER", "20100070970").replace("050101", "05010A")))
                .andExpect(jsonPath("$.code").value("INVALID_UBIGEO"));
        mvc.perform(signed(put(url, id), owner.session()).content(profile("RER", "20100070970").replace("\"RECEIPT\"", "\"FAX\"")))
                .andExpect(jsonPath("$.code").value("INVALID_DEFAULT_DOCUMENT"));
        mvc.perform(signed(put(url, id), owner.session()).content("{\"regime\":\"NONE\",\"defaultDocument\":\"RECEIPT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.defaultDocument").value("TICKET"));
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/test")).andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/go-live")).andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        enableExtra(owner);
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/test")).andExpect(jsonPath("$.code").value("SETUP_INCOMPLETE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", id), owner.session())
                        .content("{\"fileBase64\":\"no es base64!!\",\"password\":\"x\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.code").value("CERTIFICATE_UNUSABLE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", id), owner.session())
                        .content("{\"fileBase64\":\"AAAA\",\"password\":\"x\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.code").value("CERTIFICATE_UNUSABLE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/sol", id), owner.session())
                        .content("{\"user\":\"a-b\",\"password\":\"clave\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.code").value("INVALID_SOL_USER"));
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/go-live")).andExpect(jsonPath("$.code").value("TEST_REQUIRED"));
        store.markTested(id);
        mvc.perform(post.apply("/api/v1/businesses/{id}/einvoice/go-live")).andExpect(jsonPath("$.code").value("SOL_REQUIRED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/availability", id, branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.blockedReason").exists());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{branch}/einvoice/receipts", id, branch(owner)).param("day", "2026-01-01").cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/tax", id, UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void theSunatTestIsAnsweredInPlainWordsAndCannotBeRepeatedAtOnce() throws Exception {
        var owner = readyBusiness("GENERAL");
        var test = "/api/v1/businesses/{id}/einvoice/test";
        // Tests never reach SUNAT: the closed local port answers like an absent tax office.
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(test, owner.businessId()), owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No pudimos comunicarnos")));
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(test, owner.businessId()), owner.session()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TEST_TOO_SOON"));
        var product = serviceLine(owner, "Lavado", 1_000);
        var productId = com.jayway.jsonpath.JsonPath.<String>read(product, "$.productId");
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), productId), owner.session())
                        .content("{\"treatment\":\"TAXED\",\"rateBasisPoints\":0}"))
                .andExpect(jsonPath("$.code").value("INVALID_TAX_RATE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), productId), owner.session())
                        .content("{\"treatment\":\"UNAFFECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoicing").value(true));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), productId).cookie(owner.session()))
                .andExpect(jsonPath("$.treatment").value("UNAFFECTED"));
        sale(owner, product, "{\"kind\":\"RECEIPT\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.unaffectedCents").value(1_000))
                .andExpect(jsonPath("$.receipt.taxCents").value(0));
        sale(owner, product, "{\"kind\":\"CREDIT_NOTE\"}").andExpect(jsonPath("$.code").value("INVALID_RECEIPT_KIND"));
        sale(owner, product, "{\"kind\":\"RECEIPT\",\"buyer\":{\"documentType\":\"PASSPORT\",\"documentNumber\":\"AB123456\",\"name\":\"John  Smith\"}}")
                .andExpect(jsonPath("$.receipt.buyer.name").value("John Smith"));
    }

    @Test
    void remarksDuplicatesAndRefusedSummariesAreEachHandled() throws Exception {
        var owner = readyBusiness("GENERAL");
        var businessId = owner.businessId();
        var branch = UUID.fromString(branch(owner));
        var observed = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var duplicate = issue(businessId, branch, Kind.INVOICE, new Buyer("RUC", "10467793549", "Juan Pérez"));
        var yesterday = clock.instant().minus(java.time.Duration.ofDays(1));
        var boleta = store.inTransaction(businessId, () -> receipts.issue(businessId, withTime(request(Kind.RECEIPT, branch, Buyer.anonymous()), yesterday)));

        var bills = new java.util.concurrent.ConcurrentLinkedDeque<com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer>();
        var summaries = new java.util.concurrent.ConcurrentLinkedDeque<com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer>();
        var told = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var channel = new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel() {
            public Answer sendBill(Access access, String fileName, byte[] xml) {
                return bills.removeFirst();
            }

            public Answer sendSummary(Access access, String fileName, byte[] xml) {
                return summaries.removeFirst();
            }

            public Answer status(Access access, String ticket) {
                return summaries.removeFirst();
            }
        };
        var dispatcher = new com.businessplatform.einvoice.application.ReceiptDispatcher(store, channel, sealer, (id, title, body, url) -> told.add(title), clock, false, writer, signing);
        bills.add(new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer("4252", "Aceptada", List.of("4252 - observación"), new byte[] {1}, null));
        bills.add(new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer("1033", "Registrado previamente", List.of(), null, null));
        summaries.add(com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer.nothing("SUNAT no responde"));

        dispatcher.send(businessId);
        assertThat(store.find(businessId, observed.id()).orElseThrow().status()).isEqualTo("OBSERVED");
        assertThat(store.find(businessId, observed.id()).orElseThrow().responseNote()).contains("observación");
        assertThat(store.find(businessId, duplicate.id()).orElseThrow().status()).isEqualTo("ACCEPTED");
        assertThat(store.find(businessId, boleta.id()).orElseThrow().status()).isEqualTo("IN_SUMMARY");

        // The summary got no answer; on the next try SUNAT refuses it, and its receipt goes back to wait.
        tenancy.open(businessId).jdbc().update("UPDATE einvoice_batch SET next_attempt_at = '-infinity'");
        summaries.add(new com.businessplatform.einvoice.application.port.ElectronicReceiptChannel.Answer("2072", "Formato del resumen inválido", List.of(), null, null));
        dispatcher.send(businessId);
        assertThat(store.find(businessId, boleta.id()).orElseThrow().status()).isEqualTo("SIGNED");
        assertThat(told).contains("SUNAT rechazó un resumen de boletas");
    }

    private static IssueRequest withTime(IssueRequest request, java.time.Instant at) {
        return new IssueRequest(request.kind(), request.sourceType(), request.sourceId(), request.branchId(), request.actorId(), at, request.buyer(),
                request.lines(), request.corrects(), request.reasonCode(), request.reason());
    }

    @Autowired
    com.businessplatform.einvoice.application.port.UblWriter writer;

    @Autowired
    com.businessplatform.einvoice.application.BusinessSigning signing;

    @Autowired
    com.businessplatform.tenancy.SecretSealer sealer;

    @Autowired
    java.time.Clock clock;

    @Test
    void secretsChangeOnlyAfterThePersonConfirmsWhoTheyAre() throws Exception {
        var owner = registerBusiness();
        enableExtra(owner);
        try (var in = EInvoiceApiTests.class.getResourceAsStream("/einvoice/test-certificate.p12")) {
            var file = Base64.getEncoder().encodeToString(in.readAllBytes());
            mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                            .content("{\"fileBase64\":\"%s\",\"password\":\"prueba123\",\"proof\":{\"password\":\"no es mi clave\"}}".formatted(file)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
            mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                            .content("{\"fileBase64\":\"%s\",\"password\":\"prueba123\"}".formatted(file)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/sol", owner.businessId()), owner.session())
                        .content("{\"user\":\"factura1\",\"password\":\"clave-sol\",\"proof\":{\"password\":\"no es mi clave\"}}"))
                .andExpect(status().isUnauthorized());
        assertThat(store.credential(owner.businessId()).hasCertificate()).isFalse();
        assertThat(store.credential(owner.businessId()).hasSol()).isFalse();
    }

    @Test
    void aWrongCertificatePasswordIsExplained() throws Exception {
        var owner = registerBusiness();
        enableExtra(owner);
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session())
                        .content(certificate("otra")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CERTIFICATE_UNUSABLE"));
    }

    private Owner readyBusiness(String regime) throws Exception {
        var owner = registerBusiness();
        enableExtra(owner);
        var ruc = "NRUS".equals(regime) ? "10467793549" : "20100070970";
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session()).content(profile(regime, ruc)))
                .andExpect(status().isOk());
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session()).content(certificate("prueba123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateSubject").value(org.hamcrest.Matchers.containsString("Negocio de Prueba")));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/sol", owner.businessId()), owner.session())
                        .content("{\"user\":\"factura1\",\"password\":\"clave-sol\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solUser").value("FACTURA1"));
        // The real test reaches SUNAT; here the passed test is recorded directly, then the business goes live.
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/businesses/{id}/einvoice/go-live", owner.businessId()), owner.session()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TEST_REQUIRED"));
        store.markTested(owner.businessId());
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/businesses/{id}/einvoice/go-live", owner.businessId()), owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(true));
        return owner;
    }

    @Autowired
    com.businessplatform.category.PaidExtras paidExtras;

    /** The platform turns the extra on once the business pays; the business itself cannot. */
    private void enableExtra(Owner owner) throws Exception {
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[\"ELECTRONIC_INVOICING\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PAID_EXTRA"));
        paidExtras.grant(owner.businessId(), com.businessplatform.category.domain.BusinessCapability.ELECTRONIC_INVOICING, UUID.randomUUID());
        // Changing the free abilities later keeps the extra the business paid for.
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[\"MISC_ITEMS\"]}"))
                .andExpect(status().is2xxSuccessful());
        assertThat(store.extraEnabled(owner.businessId())).isTrue();
    }

    private ElectronicReceipts.IssuedReceipt issue(UUID businessId, UUID branch, Kind kind, Buyer buyer) {
        return store.inTransaction(businessId, () -> receipts.issue(businessId, request(kind, branch, buyer)));
    }

    private static IssueRequest request(Kind kind, UUID branch, Buyer buyer) {
        return new IssueRequest(kind, "SALE", UUID.randomUUID(), branch, UUID.randomUUID(), null, buyer,
                List.of(new Line(UUID.randomUUID(), "Arroz 1 kg", 2_000, 1_000, 2_000)), null, null, null);
    }

    private static String profile(String regime, String ruc) {
        return """
                {"regime":"%s","ruc":"%s","legalName":"Bodega Rosita E.I.R.L.","tradeName":"Bodega Rosita",
                 "address":"Jr. Callao 123, Huamanga","ubigeo":"050101","defaultDocument":"RECEIPT"}
                """.formatted(regime, ruc);
    }

    private static String certificate(String password) throws Exception {
        try (var in = EInvoiceApiTests.class.getResourceAsStream("/einvoice/test-certificate.p12")) {
            return "{\"fileBase64\":\"%s\",\"password\":\"%s\",\"proof\":{\"password\":\"%s\"}}"
                    .formatted(Base64.getEncoder().encodeToString(in.readAllBytes()), password, PASSWORD);
        }
    }
}
