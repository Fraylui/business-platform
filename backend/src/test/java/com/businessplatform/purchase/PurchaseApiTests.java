package com.businessplatform.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class PurchaseApiTests extends PlatformIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Lima"));

    @Autowired
    private TenancyService tenancy;

    /** A product sold by unit and bought by the box of 12. */
    private record Product(String id, String unitId, String boxId) {

        String line(long boxes, long totalCents) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"totalCents\":%d}".formatted(id, boxId, boxes * 1000, totalCents);
        }
    }

    @Test
    void aPurchaseAddsStockAndCostInOneStep() throws Exception {
        var owner = registerBusiness();
        var milk = product(owner);
        var supplier = supplier(owner);

        var created = buy(owner.session(), owner, """
                {"branchId":"%s","supplierId":"%s","lines":[%s],"payment":{"method":"CASH","amountCents":9600}}
                """.formatted(branch(owner), supplier, milk.line(2, 9_600)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CP-00000001"))
                .andExpect(jsonPath("$.totalCents").value(9_600))
                .andExpect(jsonPath("$.owedCents").value(0))
                .andExpect(jsonPath("$.withoutDocument").value(true))
                .andExpect(jsonPath("$.supplierName").value("Andina (Distribuidora Andina S.A.C.)"))
                .andExpect(jsonPath("$.lines[0].presentationName").value("Caja x12"))
                .andExpect(jsonPath("$.lines[0].baseQuantity").value(24_000))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), milk.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.stock").value(24_000))
                .andExpect(jsonPath("$.stockValueCents").value(9_600));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/movements", owner.businessId(), milk.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].type").value("PURCHASE"));
        mvc.perform(get("/api/v1/businesses/{id}/purchases/{p}", owner.businessId(), JsonPath.<String>read(created, "$.id")).cookie(owner.session()))
                .andExpect(jsonPath("$.payments", hasSize(1)))
                .andExpect(jsonPath("$.payments[0].method").value("CASH"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/purchases", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].code").value("CP-00000001"));
    }

    @Test
    void aPurchaseOnCreditIsOwedUntilPaid() throws Exception {
        var owner = registerBusiness();
        var milk = product(owner);
        var supplier = supplier(owner);
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-day-movements", owner.businessId(), branch(owner)), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"type\":\"FLOAT\",\"amountCents\":10000}"))
                .andExpect(status().isCreated());

        var created = buy(owner.session(), owner, """
                {"branchId":"%s","supplierId":"%s","lines":[%s],"payment":{"method":"CASH","amountCents":1000,"fromRegister":true},"dueOn":"%s",
                 "document":{"type":"INVOICE","series":"F001","number":"123"}}
                """.formatted(branch(owner), supplier, milk.line(2, 9_600), TODAY.plusDays(15)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owedCents").value(8_600))
                .andExpect(jsonPath("$.withoutDocument").value(false))
                .andReturn().getResponse().getContentAsString();
        var purchaseId = JsonPath.<String>read(created, "$.id");

        mvc.perform(get("/api/v1/businesses/{id}/suppliers/{s}", owner.businessId(), supplier).cookie(owner.session())).andExpect(jsonPath("$.owedCents").value(8_600));
        payables(owner)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].owedCents").value(8_600))
                .andExpect(jsonPath("$[0].dueOn").value(TODAY.plusDays(15).toString()))
                .andExpect(jsonPath("$[0].overdue").value(false));
        var key = UUID.randomUUID().toString();
        for (var attempt = 0; attempt < 2; attempt++) {
            pay(owner.session(), owner, purchaseId, key, "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":5000,\"fromRegister\":true}".formatted(branch(owner)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.owedCents").value(3_600));
        }
        pay(owner.session(), owner, purchaseId, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"YAPE\",\"amountCents\":4000}".formatted(branch(owner)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_DEBT"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.supplierPaymentsCents").value(6_000))
                .andExpect(jsonPath("$.expectedCashCents").value(4_000));

        pay(owner.session(), owner, purchaseId, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"TRANSFER\",\"amountCents\":3600}".formatted(branch(owner)))
                .andExpect(jsonPath("$.owedCents").value(0));
        payables(owner).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theCostLeavesTheIgvOutOnlyWhenTheBusinessRecoversIt() throws Exception {
        var owner = registerBusiness();
        var milk = product(owner);
        var supplier = supplier(owner);
        var invoice = """
                {"branchId":"%s","supplierId":"%s","lines":[%s],"payment":{"method":"TRANSFER","amountCents":11800},
                 "document":{"type":"INVOICE","series":"F001","number":"%s"}}
                """;

        buy(owner.session(), owner, invoice.formatted(branch(owner), supplier, milk.line(1, 11_800), "1"))
                .andExpect(jsonPath("$.taxCents").value(0))
                .andExpect(jsonPath("$.lines[0].costCents").value(11_800));
        mvc.perform(signed(put("/api/v1/businesses/{id}/purchase-settings", owner.businessId()), owner.session()).content("{\"usesTaxCredit\":true}"))
                .andExpect(status().isNoContent());
        buy(owner.session(), owner, invoice.formatted(branch(owner), supplier, milk.line(1, 11_800), "2"))
                .andExpect(jsonPath("$.taxCents").value(1_800))
                .andExpect(jsonPath("$.lines[0].costCents").value(10_000));
        buy(owner.session(), owner, """
                {"branchId":"%s","lines":[%s],"payment":{"method":"CASH","amountCents":11800},"document":{"type":"RECEIPT","number":"9"}}
                """.formatted(branch(owner), milk.line(1, 11_800)))
                .andExpect(jsonPath("$.taxCents").value(0))
                .andExpect(jsonPath("$.lines[0].costCents").value(11_800));

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), milk.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.stockValueCents").value(33_600));
    }

    @Test
    void aPriceChangesOnlyWhenSomeoneAllowedAcceptsIt() throws Exception {
        var owner = registerBusiness();
        var milk = product(owner);
        var warehouse = worker(owner, "WAREHOUSE");
        var withPrice = """
                {"branchId":"%s","lines":[%s],"payment":{"method":"CASH","amountCents":9600},
                 "priceChanges":[{"productId":"%s","presentationId":"%s","seenPriceCents":%d,"newPriceCents":%d}]}
                """;

        buy(warehouse, owner, withPrice.formatted(branch(owner), milk.line(2, 9_600), milk.id(), milk.unitId(), 500, 550))
                .andExpect(status().isForbidden());
        buy(owner.session(), owner, withPrice.formatted(branch(owner), milk.line(2, 9_600), milk.id(), milk.unitId(), 450, 550))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICE_CHANGED"));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), milk.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.stock").value(0))
                .andExpect(jsonPath("$.presentations[0].priceCents").value(500));

        buy(warehouse, owner, "{\"branchId\":\"%s\",\"lines\":[%s],\"payment\":{\"method\":\"CASH\",\"amountCents\":9600}}".formatted(branch(owner), milk.line(2, 9_600)))
                .andExpect(status().isCreated());
        buy(owner.session(), owner, withPrice.formatted(branch(owner), milk.line(2, 9_600), milk.id(), milk.unitId(), 500, 550))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), milk.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.presentations[0].priceCents").value(550));
    }

    @Test
    void purchasesMustMakeSense() throws Exception {
        var owner = registerBusiness();
        var milk = product(owner);
        var supplier = supplier(owner);
        var cashier = worker(owner, "CASHIER");
        var plain = "{\"branchId\":\"%s\",%s\"lines\":[%s],\"payment\":%s}";

        buy(cashier, owner, plain.formatted(branch(owner), "", milk.line(1, 4_800), "{\"method\":\"CASH\",\"amountCents\":4800}")).andExpect(status().isForbidden());
        buy(owner.session(), owner, plain.formatted(branch(owner), "\"dueOn\":\"%s\",".formatted(TODAY.plusDays(7)), milk.line(1, 4_800), "null"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SUPPLIER_REQUIRED"));
        buy(owner.session(), owner, plain.formatted(branch(owner), "\"supplierId\":\"%s\",".formatted(supplier), milk.line(1, 4_800), "null"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DUE_DATE_REQUIRED"));
        buy(owner.session(), owner, plain.formatted(branch(owner), "\"purchasedOn\":\"%s\",".formatted(TODAY.plusDays(1)), milk.line(1, 4_800),
                        "{\"method\":\"CASH\",\"amountCents\":4800}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PURCHASE_DATE"));
        buy(owner.session(), owner, plain.formatted(branch(owner), "", milk.line(1, 4_800), "{\"method\":\"CASH\",\"amountCents\":5000}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_DEBT"));
        buy(worker(owner, "WAREHOUSE"), owner, plain.formatted(branch(owner), "", milk.line(1, 4_800), "{\"method\":\"CASH\",\"amountCents\":4800,\"fromRegister\":true}"))
                .andExpect(status().isForbidden());
        var invoice = "\"supplierId\":\"%s\",\"document\":{\"type\":\"INVOICE\",\"series\":\"F001\",\"number\":\"77\"},".formatted(supplier);
        buy(owner.session(), owner, plain.formatted(branch(owner), invoice, milk.line(1, 4_800), "{\"method\":\"CASH\",\"amountCents\":4800}")).andExpect(status().isCreated());
        buy(owner.session(), owner, plain.formatted(branch(owner), invoice, milk.line(1, 4_800), "{\"method\":\"CASH\",\"amountCents\":4800}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_DOCUMENT_TAKEN"));
    }

    @Test
    void purchasesCannotBeAlteredNorSeenFromOtherBusinesses() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var milk = product(owner);
        var created = buy(owner.session(), owner, "{\"branchId\":\"%s\",\"lines\":[%s],\"payment\":{\"method\":\"CASH\",\"amountCents\":4800}}"
                        .formatted(branch(owner), milk.line(1, 4_800)))
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var jdbc = tenancy.open(owner.businessId()).jdbc();

        for (var table : List.of("purchase", "purchase_line", "purchase_payment")) {
            assertThatThrownBy(() -> jdbc.update("DELETE FROM " + table)).hasMessageContaining("append-only");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase", Long.class)).isEqualTo(1);
        mvc.perform(get("/api/v1/businesses/{id}/purchases/{p}", owner.businessId(), id).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/purchases/{p}", stranger.businessId(), id).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    @Test
    void aBranchRoleOnlySeesAndPaysItsOwnBranch() throws Exception {
        var owner = registerBusiness();
        var milk = product(owner);
        var supplier = supplier(owner);
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        var other = jdbc.queryForObject("INSERT INTO branch (name) VALUES ('Mercado Central') RETURNING id", UUID.class);
        jdbc.update("INSERT INTO branch_cash_setting (branch_id) VALUES (?) ON CONFLICT DO NOTHING", other);
        var elsewhere = buy(owner.session(), owner, """
                {"branchId":"%s","supplierId":"%s","lines":[%s],"dueOn":"%s"}
                """.formatted(other, supplier, milk.line(1, 4_800), TODAY.plusDays(5)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var elsewhereId = JsonPath.<String>read(elsewhere, "$.id");
        var manager = worker(owner, "MANAGER");

        mvc.perform(get("/api/v1/businesses/{id}/purchases/{p}", owner.businessId(), elsewhereId).cookie(manager)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/purchases", owner.businessId(), other).cookie(manager)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/purchase-payables", owner.businessId()).cookie(manager)).andExpect(jsonPath("$", hasSize(0)));
        pay(manager, owner, elsewhereId, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":100}".formatted(branch(owner)))
                .andExpect(status().isNotFound());
        payables(owner).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void reorderSuggestsWhatToBuyFromTheLastSupplierInItsPackSize() throws Exception {
        var owner = registerBusiness();
        var supplier = supplier(owner);
        var milk = product(owner);
        buy(owner.session(), owner, """
                {"branchId":"%s","supplierId":"%s","lines":[%s],"payment":{"method":"CASH","amountCents":9600}}
                """.formatted(branch(owner), supplier, milk.line(2, 9_600)))
                .andExpect(status().isCreated());
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":14000,\"seenPriceCents\":500}]}"
                                .formatted(branch(owner), milk.id(), milk.unitId())))
                .andExpect(status().isCreated());

        // 14 cans in four weeks is half a can a day; 10 left last 20 days, so two weeks need nothing more.
        reorder(owner, 14).andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(0));
        reorder(owner, 30)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].supplierName").value("Andina"))
                .andExpect(jsonPath("$.groups[0].items[0].daysLeft").value(20))
                .andExpect(jsonPath("$.groups[0].items[0].suggested").value(5_000))
                .andExpect(jsonPath("$.groups[0].items[0].presentationName").value("Caja x12"))
                .andExpect(jsonPath("$.groups[0].items[0].presentations").value(1))
                .andExpect(jsonPath("$.groups[0].items[0].costCents").value(4_800))
                .andExpect(jsonPath("$.groups[0].costCents").value(4_800));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reorder", owner.businessId(), branch(owner)).param("days", "30").cookie(worker(owner, "CASHIER")))
                .andExpect(status().isForbidden());
    }

    private ResultActions reorder(Owner owner, int days) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reorder", owner.businessId(), branch(owner)).param("days", String.valueOf(days)).cookie(owner.session()));
    }

    private ResultActions buy(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/purchases", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions pay(Cookie session, Owner owner, String purchaseId, String key, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/purchases/{p}/payments", owner.businessId(), purchaseId), session)
                .header("Idempotency-Key", key)
                .content(body));
    }

    private ResultActions payables(Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/purchase-payables", owner.businessId()).cookie(owner.session()));
    }

    private String supplier(Owner owner) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/suppliers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\"Distribuidora Andina S.A.C.\",\"tradeName\":\"Andina\"},\"creditDays\":15}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private Product product(Owner owner) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Leche Gloria","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Lata","factor":1000,"priceCents":500},{"name":"Caja x12","factor":12000,"priceCents":5500}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return new Product(id, JsonPath.read(detail, "$.presentations[0].id"), JsonPath.read(detail, "$.presentations[1].id"));
    }
}
