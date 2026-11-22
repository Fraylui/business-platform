package com.businessplatform.taxmonth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class TaxMonthApiTests extends PlatformIntegrationTest {

    @Autowired
    private TenancyService tenancy;

    @Test
    void theMonthAddsUpSalesTaxesAndWarnings() throws Exception {
        var owner = registerBusiness();
        becomes(owner, "RMT", "20100070970");
        var taxed = product(owner, "Gaseosa", 1_180);
        var exempt = product(owner, "Papa", 500);
        tenancy.open(owner.businessId()).jdbc().update("UPDATE product SET tax_treatment = 'EXEMPT' WHERE id = ?::uuid", exempt);
        sell(owner, taxed, 1_180);
        sell(owner, exempt, 500);

        month(owner, YearMonth.now(ZoneId.of("America/Lima")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regime").value("RMT"))
                .andExpect(jsonPath("$.sales.totalCents").value(1_680))
                .andExpect(jsonPath("$.sales.taxedValueCents").value(1_000))
                .andExpect(jsonPath("$.sales.taxCents").value(180))
                .andExpect(jsonPath("$.sales.exemptCents").value(500))
                .andExpect(jsonPath("$.igvBalanceCents").value(180))
                .andExpect(jsonPath("$.income.cents").value(15))
                .andExpect(jsonPath("$.income.rateBasisPoints").value(100))
                .andExpect(jsonPath("$.nuevoRus").doesNotExist());

        // A S/ 2 360 invoice paid in cash in January: its IGV counts, and SUNAT would not accept it without a bank.
        purchase(owner, LocalDate.of(2026, 1, 10), 236_000, 36_000, "CASH");
        purchase(owner, LocalDate.of(2026, 1, 12), 300_000, 0, "TRANSFER");
        month(owner, YearMonth.of(2026, 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value("2026-02-16"))
                .andExpect(jsonPath("$.purchases.totalCents").value(536_000))
                .andExpect(jsonPath("$.purchases.taxCents").value(36_000))
                .andExpect(jsonPath("$.igvBalanceCents").value(-36_000))
                .andExpect(jsonPath("$.cashPurchases.length()").value(1))
                .andExpect(jsonPath("$.cashPurchases[0].cashCents").value(236_000));
    }

    @Test
    void theNuevoRusPaysAFeeAndNoIgv() throws Exception {
        var owner = registerBusiness();
        becomes(owner, "NRUS", "10467793543");
        purchase(owner, LocalDate.of(2026, 3, 5), 600_000, 0, "TRANSFER");
        month(owner, YearMonth.of(2026, 3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value("2026-04-21"))
                .andExpect(jsonPath("$.igvBalanceCents").value(0))
                .andExpect(jsonPath("$.income.cents").value(0))
                .andExpect(jsonPath("$.nuevoRus.category").value("TWO"))
                .andExpect(jsonPath("$.nuevoRus.feeCents").value(5_000))
                .andExpect(jsonPath("$.nuevoRus.nearMonthCap").value(false));
    }

    @Test
    void onlyTheOwnerOrWhoConfiguresSeesItAndOnlyWithARuc() throws Exception {
        var owner = registerBusiness();
        month(owner, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_RUC"));
        becomes(owner, "RER", "20100070970");
        month(owner, null).andExpect(status().isOk());
        month(owner, YearMonth.now(ZoneId.of("America/Lima")).plusMonths(1)).andExpect(status().isUnprocessableContent());
        mvc.perform(get("/api/v1/businesses/{id}/tax-month", owner.businessId()).cookie(worker(owner, "CASHIER")))
                .andExpect(status().isForbidden());
        var stranger = registerBusiness();
        mvc.perform(get("/api/v1/businesses/{id}/tax-month", owner.businessId()).cookie(stranger.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void theMonthIsComparedWithWhatSunatHas() throws Exception {
        var owner = registerBusiness();
        becomes(owner, "RMT", "20100070970");
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        var supplier = UUID.randomUUID();
        jdbc.update("INSERT INTO supplier (id, kind, legal_name, document_type, document_number, created_by) VALUES (?, 'COMPANY', 'DISTRIBUIDORA SAC', 'RUC', '20512345678', ?)",
                supplier, UUID.randomUUID());
        var branch = UUID.fromString(branch(owner));
        jdbc.update("""
                INSERT INTO purchase (id, number, supplier_id, branch_id, purchased_on, document_type, document_series, document_number, total_cents, tax_cents, recorded_by)
                VALUES (?, 1, ?, ?, '2026-10-05', 'INVOICE', 'F001', '123', 11800, 1800, ?), (?, 2, ?, ?, '2026-10-06', 'INVOICE', 'F001', '124', 5000, 763, ?)
                """, UUID.randomUUID(), supplier, branch, UUID.randomUUID(), UUID.randomUUID(), supplier, branch, UUID.randomUUID());
        var proposal = String.join("\n",
                com.businessplatform.taxmonth.domain.SireFileTests.purchase("F001", "00000123", "20512345678", "DISTRIBUIDORA SAC", "18.00", "118.00"),
                com.businessplatform.taxmonth.domain.SireFileTests.purchase("F009", "77", "20600000001", "QUIEN SABE SAC", "90.00", "590.00"));
        var body = "{\"fileName\":\"LE20100070970202610000804000011.txt\",\"contentBase64\":\"%s\"}"
                .formatted(java.util.Base64.getEncoder().encodeToString(proposal.getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        check(owner, body).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        jdbc.update("INSERT INTO business_capability (capability) VALUES ('SUNAT_CHECK')");
        check(owner, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.book").value("RCE"))
                .andExpect(jsonPath("$.period").value("2026-10"))
                .andExpect(jsonPath("$.result.matched").value(1))
                .andExpect(jsonPath("$.result.onlyInSunat[0].counterpartName").value("QUIEN SABE SAC"))
                .andExpect(jsonPath("$.result.onlyRecorded[0].number").value(124));
        check(owner, body.replace(java.util.Base64.getEncoder().encodeToString(proposal.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                java.util.Base64.getEncoder().encodeToString(proposal.replace("20100070970", "20999999999").getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTHER_RUC"));
        mvc.perform(signed(post("/api/v1/businesses/{id}/tax-month/sunat-check", owner.businessId()), worker(owner, "CASHIER")).content(body))
                .andExpect(status().isForbidden());
    }

    private ResultActions check(Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/tax-month/sunat-check", owner.businessId()), owner.session()).content(body));
    }

    private void becomes(Owner owner, String regime, String ruc) {
        tenancy.open(owner.businessId()).jdbc().update("UPDATE tax_profile SET regime = ?, ruc = ?", regime, ruc);
    }

    private ResultActions month(Owner owner, YearMonth month) throws Exception {
        var request = get("/api/v1/businesses/{id}/tax-month", owner.businessId()).cookie(owner.session());
        return mvc.perform(month == null ? request : request.param("month", month.toString()));
    }

    private void purchase(Owner owner, LocalDate day, long totalCents, long taxCents, String method) throws Exception {
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        var id = UUID.randomUUID();
        var branch = UUID.fromString(branch(owner));
        var number = jdbc.queryForObject("SELECT coalesce(max(number), 0) + 1 FROM purchase", Long.class);
        jdbc.update("""
                INSERT INTO purchase (id, number, branch_id, purchased_on, document_type, document_number, total_cents, tax_cents, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, number, branch, day, taxCents > 0 ? "INVOICE" : null, taxCents > 0 ? "123" : null, totalCents, taxCents, UUID.randomUUID());
        jdbc.update("INSERT INTO purchase_payment (purchase_id, amount_cents, method, branch_id, recorded_by) VALUES (?, ?, ?, ?, ?)",
                id, totalCents, method, branch, UUID.randomUUID());
    }

    private String product(Owner owner, String name, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":1000}".formatted(id, branch(owner))))
                .andExpect(status().isCreated());
        return id;
    }

    private void sell(Owner owner, String productId, int priceCents) throws Exception {
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var presentation = JsonPath.<String>read(detail, "$.presentations[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":%d}]}"
                                .formatted(branch(owner), productId, presentation, priceCents)))
                .andExpect(status().isCreated());
    }
}
