package com.businessplatform.einvoice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.category.PaidExtra;
import com.businessplatform.category.PaidExtras;
import com.businessplatform.einvoice.ElectronicReceipts.Buyer;
import com.businessplatform.einvoice.ElectronicReceipts.IssueRequest;
import com.businessplatform.einvoice.ElectronicReceipts.Kind;
import com.businessplatform.einvoice.ElectronicReceipts.Line;
import com.businessplatform.einvoice.application.BusinessSigning;
import com.businessplatform.einvoice.application.ReceiptDispatcher;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.UblWriter;
import com.businessplatform.tenancy.SecretSealer;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** A business ready to invoice, sales with a receipt, and the pieces every invoicing test shares. */
abstract class EInvoiceTestSupport extends PlatformIntegrationTest {

    @Autowired
    protected ElectronicReceipts receipts;

    @Autowired
    protected EInvoiceStore store;

    @Autowired
    protected TenancyService tenancy;


    @Autowired
    protected UblWriter writer;

    @Autowired
    protected BusinessSigning signing;

    @Autowired
    protected SecretSealer sealer;

    @Autowired
    protected Clock clock;


    @Autowired
    protected PaidExtras paidExtras;

    /** The platform turns the extra on once the business pays; the business itself cannot. */

    protected String serviceLine(Owner owner, String name, int priceCents) throws Exception {
        var created = mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"SERVICE","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":%d}"
                .formatted(id, JsonPath.<String>read(detail, "$.presentations[0].id"), priceCents);
    }

    protected ResultActions sale(Owner owner, String line, String receipt) throws Exception {
        var body = "{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[%s]%s}"
                .formatted(branch(owner), line, receipt == null ? "" : ",\"receipt\":" + receipt);
        return mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }


    protected static IssueRequest withTime(IssueRequest request, Instant at) {
        return new IssueRequest(request.kind(), request.sourceType(), request.sourceId(), request.branchId(), request.actorId(), at, request.buyer(),
                request.lines(), request.corrects(), request.reasonCode(), request.reason());
    }


    protected Owner readyBusiness(String regime) throws Exception {
        var owner = registerBusiness();
        enableExtra(owner);
        var ruc = "NRUS".equals(regime) ? "10467793549" : "20100070970";
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/profile", owner.businessId()), owner.session()).content(profile(regime, ruc)))
                .andExpect(status().isOk());
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/certificate", owner.businessId()), owner.session()).content(certificate("prueba123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateSubject").value(Matchers.containsString("Negocio de Prueba")));
        mvc.perform(signed(put("/api/v1/businesses/{id}/einvoice/sol", owner.businessId()), owner.session())
                        .content("{\"user\":\"factura1\",\"password\":\"clave-sol\",\"proof\":{\"password\":\"%s\"}}".formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solUser").value("FACTURA1"));
        // The real test reaches SUNAT; here the passed test is recorded directly, then the business goes live.
        mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/einvoice/go-live", owner.businessId()), owner.session()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TEST_REQUIRED"));
        store.markTested(owner.businessId());
        mvc.perform(signed(MockMvcRequestBuilders.post("/api/v1/businesses/{id}/einvoice/go-live", owner.businessId()), owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(true));
        return owner;
    }


    protected void enableExtra(Owner owner) throws Exception {
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[\"ELECTRONIC_INVOICING\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PAID_EXTRA"));
        paidExtras.grant(owner.businessId(), PaidExtra.ELECTRONIC_INVOICING, UUID.randomUUID());
        // Changing the free abilities later keeps the extra the business paid for.
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[\"MISC_ITEMS\"]}"))
                .andExpect(status().is2xxSuccessful());
        assertThat(store.extraEnabled(owner.businessId())).isTrue();
    }

    protected ElectronicReceipts.IssuedReceipt issue(UUID businessId, UUID branch, Kind kind, Buyer buyer) {
        return store.inTransaction(businessId, () -> receipts.issue(businessId, request(kind, branch, buyer)));
    }

    protected static IssueRequest request(Kind kind, UUID branch, Buyer buyer) {
        return new IssueRequest(kind, "SALE", UUID.randomUUID(), branch, UUID.randomUUID(), null, buyer,
                List.of(new Line(UUID.randomUUID(), "Arroz 1 kg", 2_000, 1_000, 2_000)), null, null, null);
    }

    protected static String profile(String regime, String ruc) {
        return """
                {"regime":"%s","ruc":"%s","legalName":"Bodega Rosita E.I.R.L.","tradeName":"Bodega Rosita",
                 "address":"Jr. Callao 123, Huamanga","ubigeo":"050101","defaultDocument":"RECEIPT"}
                """.formatted(regime, ruc);
    }

    protected static String certificate(String password) throws Exception {
        try (var in = EInvoiceTestSupport.class.getResourceAsStream("/einvoice/test-certificate.p12")) {
            return "{\"fileBase64\":\"%s\",\"password\":\"%s\",\"proof\":{\"password\":\"%s\"}}"
                    .formatted(Base64.getEncoder().encodeToString(in.readAllBytes()), password, PASSWORD);
        }
    }

    /** A dispatcher talking to the fake SUNAT; every title told to the owners lands in {@code told}. */
    protected ReceiptDispatcher dispatcher(FakeSunat sunat, List<String> told) {
        return new ReceiptDispatcher(store, sunat, sealer, (id, title, body, url) -> told.add(title), clock, false, writer, signing);
    }
}
