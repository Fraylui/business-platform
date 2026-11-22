package com.businessplatform.einvoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.ElectronicReceipts.Buyer;
import com.businessplatform.einvoice.ElectronicReceipts.IssueRequest;
import com.businessplatform.einvoice.ElectronicReceipts.Kind;
import com.businessplatform.einvoice.ElectronicReceipts.Line;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Issuing inside the sale: numbers, signatures, regimes, rates, bags and credit notes on returns. */
class EInvoiceIssuingApiTests extends EInvoiceTestSupport {

    @Test
    void aCustomerOfTheListIsNamedOnTheReceiptAndEachBusinessDecidesWhatItAsks() throws Exception {
        var owner = readyBusiness("GENERAL");
        var id = owner.businessId();
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", id), owner.session()).content("{\"enabled\":[\"CUSTOMER_CREDIT\"]}"))
                .andExpect(status().is2xxSuccessful());
        // This business asks for the address only when invoicing, and the phone only when lending.
        mvc.perform(signed(put("/api/v1/businesses/{id}/customer-requirements", id), owner.session())
                        .content("{\"phone\":\"ON_CREDIT\",\"document\":\"NEVER\",\"address\":\"ON_INVOICE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value("ON_INVOICE"));
        var company = customer(owner, "{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\"Ferretería Los Andes S.A.C.\"},\"documentType\":\"RUC\",\"documentNumber\":\"20100070970\"}");
        var person = customer(owner, "{\"name\":{\"firstNames\":\"Rosa María\",\"paternalSurname\":\"Quispe\",\"maternalSurname\":\"Huamán\"},"
                + "\"documentType\":\"DNI\",\"documentNumber\":\"46779354\",\"creditLimitCents\":50000}");
        var line = serviceLine(owner, "Lavado de auto", 2_000);

        sale(owner, line, "{\"kind\":\"RECEIPT\",\"customerId\":\"%s\"}".formatted(person))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.buyer.documentType").value("DNI"))
                .andExpect(jsonPath("$.receipt.buyer.name").value("Rosa María Quispe Huamán"));
        sale(owner, line, "{\"kind\":\"INVOICE\",\"customerId\":\"%s\"}".formatted(company))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CUSTOMER_DATA_REQUIRED"))
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("la dirección")));
        mvc.perform(signed(put("/api/v1/businesses/{id}/customers/{c}", id, company), owner.session())
                        .content("{\"version\":1,\"customer\":{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\"Ferretería Los Andes S.A.C.\"},"
                                + "\"documentType\":\"RUC\",\"documentNumber\":\"20100070970\",\"address\":\"Av. Cusco 450, Huamanga\"}}"))
                .andExpect(status().is2xxSuccessful());
        sale(owner, line, "{\"kind\":\"INVOICE\",\"customerId\":\"%s\"}".formatted(company))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.buyer.documentNumber").value("20100070970"))
                .andExpect(jsonPath("$.receipt.buyer.name").value("Ferretería Los Andes S.A.C."));

        // Lending to her needs her phone, by this business's own rule.
        var onCredit = "{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[%s],\"credit\":{\"customerId\":\"%s\",\"amountCents\":2000}}"
                .formatted(branch(owner), line, person);
        mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales", id), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString()).content(onCredit))
                .andExpect(jsonPath("$.code").value("CUSTOMER_DATA_REQUIRED"))
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("el celular")));
    }

    private String customer(Owner owner, String body) throws Exception {
        var created = mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    @Test
    void aSaleLeftOnCreditGivesAnInvoiceOnCreditDueInTheBusinessTerm() throws Exception {
        var owner = readyBusiness("GENERAL");
        var profileUrl = "/api/v1/businesses/{id}/einvoice/profile";
        mvc.perform(signed(put(profileUrl, owner.businessId()), owner.session())
                        .content(profile("GENERAL", "20100070970").replace("\"RECEIPT\"}", "\"RECEIPT\",\"creditDays\":400}")))
                .andExpect(jsonPath("$.code").value("INVALID_CREDIT_DAYS"));
        mvc.perform(signed(put(profileUrl, owner.businessId()), owner.session())
                        .content(profile("GENERAL", "20100070970").replace("\"RECEIPT\"}", "\"RECEIPT\",\"creditDays\":30}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.creditDays").value(30));
        // This business lends: the free ability is turned on, and the paid extra stays as it was.
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[\"CUSTOMER_CREDIT\"]}"))
                .andExpect(status().is2xxSuccessful());
        var created = mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"name\":{\"firstNames\":\"Juan\",\"paternalSurname\":\"Pérez\"},\"creditLimitCents\":50000}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var customerId = JsonPath.<String>read(created, "$.id");
        var line = serviceLine(owner, "Mantenimiento de motor", 2_000);
        var body = "{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[%s],\"credit\":{\"customerId\":\"%s\",\"amountCents\":1500},"
                .formatted(branch(owner), line, customerId)
                + "\"receipt\":{\"kind\":\"INVOICE\",\"buyer\":{\"documentType\":\"RUC\",\"documentNumber\":\"10467793549\",\"name\":\"Juan Pérez\"}}}";
        var today = LocalDate.now(clock.withZone(ZoneId.of("America/Lima")));

        mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.series").value("F001"))
                .andExpect(jsonPath("$.receipt.creditCents").value(1500))
                .andExpect(jsonPath("$.receipt.creditDue").value(today.plusDays(30).toString()));
        // A receipt (boleta) never carries payment terms, even when the sale was on credit.
        var boleta = body.replace("\"kind\":\"INVOICE\"", "\"kind\":\"RECEIPT\"");
        mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(boleta))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.series").value("B001"))
                .andExpect(jsonPath("$.receipt.creditCents").doesNotExist());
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
                .andExpect(jsonPath("$.receipt.qr").value(Matchers.startsWith("20100070970|01|F001|1|3.05|20.00|")))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/businesses/{id}/sales/{sale}", owner.businessId(), JsonPath.<String>read(sold, "$.id")).cookie(owner.session()))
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


    @Test
    void aReturnOfASaleWithAnInvoiceIssuesItsCreditNote() throws Exception {
        var owner = readyBusiness("GENERAL");
        var line = serviceLine(owner, "Corte de cabello", 2_000);
        var sold = sale(owner, line, "{\"kind\":\"INVOICE\",\"buyer\":{\"documentType\":\"RUC\",\"documentNumber\":\"10467793549\",\"name\":\"Juan Pérez\"}}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var saleId = JsonPath.<String>read(sold, "$.id");
        mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales/{sale}/void", owner.businessId(), saleId), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"El cliente se arrepintió\"}"))
                .andExpect(status().is2xxSuccessful());
        var notes = tenancy.open(owner.businessId()).jdbc().queryForList(
                "SELECT series || '-' || number FROM einvoice_receipt WHERE kind = 'CREDIT_NOTE'", String.class);
        assertThat(notes).containsExactly("FC01-1");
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

        var created = mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Bolsa","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":60}]}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var bagId = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), bagId), owner.session())
                        .content("{\"treatment\":\"EXEMPT\",\"plasticBag\":true}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/tax", owner.businessId(), bagId), owner.session())
                        .content("{\"treatment\":\"TAXED\",\"rateBasisPoints\":1800,\"plasticBag\":true}"))
                .andExpect(status().isOk());
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), bagId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var bagLine = "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":2000,\"seenPriceCents\":60}"
                .formatted(bagId, JsonPath.<String>read(detail, "$.presentations[0].id"));
        sale(owner, bagLine, "{\"kind\":\"RECEIPT\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.bagTaxCents").value(100))
                .andExpect(jsonPath("$.receipt.taxCents").value(3))
                .andExpect(jsonPath("$.receipt.payableCents").value(120));
    }
}
