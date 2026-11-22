package com.businessplatform.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.event.application.EventProcessor;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AutomationRulesApiTests extends PlatformIntegrationTest {

    @Autowired
    EventProcessor processor;

    @Test
    void aBigSaleTellsTheOwnerOnceAndASmallOneDoesNot() throws Exception {
        var owner = registerBusiness();
        mvc.perform(signed(post("/api/v1/businesses/{id}/automation-rules", owner.businessId()), owner.session())
                        .content("""
                                {"name":"Venta grande","trigger":"SALE_COMPLETED","enabled":true,
                                 "conditions":[{"fact":"TOTAL","operator":"GREATER_THAN","value":"1000"}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary").value("Cuando haya una venta y el monto sea mayor a S/ 10.00, avísame."));

        var product = product(owner, 3500);
        sell(owner, product, 3500);
        sell(owner, product, 3500);
        var cheap = product(owner, 350);
        sell(owner, cheap, 350);

        var notices = awaitNotices(owner, 2);
        assertThat(notices).hasSize(2);
        mvc.perform(get("/api/v1/businesses/{id}/automation-notices", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].title").value("Venta grande"))
                .andExpect(jsonPath("$[0].body").value("Venta de S/ 35.00 en efectivo."));
        mvc.perform(get("/api/v1/businesses/{id}/automation-runs", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].outcome").value("NOTIFIED"));

        // A second pass over the same events never tells the owner again.
        processor.drain(owner.businessId());
        assertThat(awaitNotices(owner, 2)).hasSize(2);
    }

    @Test
    void rulesAreCheckedChangedAndRemovedOnlyByWhoConfiguresTheBusiness() throws Exception {
        var owner = registerBusiness();
        mvc.perform(signed(post("/api/v1/businesses/{id}/automation-rules", owner.businessId()), owner.session())
                        .content("""
                                {"name":"Raro","trigger":"CASH_CLOSED","enabled":true,
                                 "conditions":[{"fact":"METHOD","operator":"EQUALS","value":"CASH"}]}
                                """))
                .andExpect(status().isUnprocessableContent());

        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/automation-rules", owner.businessId()), owner.session())
                        .content("""
                                {"name":"Caja descuadrada","trigger":"CASH_CLOSED","enabled":true,
                                 "conditions":[{"fact":"DIFFERENCE","operator":"AT_LEAST_ABSOLUTE","value":"1000"}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var ruleId = JsonPath.<String>read(created, "$.id");

        var seller = worker(owner, "CASHIER");
        mvc.perform(get("/api/v1/businesses/{id}/automation-rules", owner.businessId()).cookie(seller)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/automation-notices", owner.businessId()).cookie(seller)).andExpect(status().isForbidden());

        mvc.perform(signed(put("/api/v1/businesses/{id}/automation-rules/{r}", owner.businessId(), ruleId), owner.session())
                        .content("""
                                {"version":0,"rule":{"name":"Caja descuadrada","trigger":"CASH_CLOSED","enabled":false,"conditions":[]}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.version").value(1));
        mvc.perform(signed(put("/api/v1/businesses/{id}/automation-rules/{r}", owner.businessId(), ruleId), owner.session())
                        .content("""
                                {"version":0,"rule":{"name":"Otra","trigger":"CASH_CLOSED","enabled":true,"conditions":[]}}
                                """))
                .andExpect(status().isConflict());

        mvc.perform(signed(delete("/api/v1/businesses/{id}/automation-rules/{r}", owner.businessId(), ruleId), owner.session())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{id}/automation-rules", owner.businessId()).cookie(owner.session())).andExpect(jsonPath("$.length()").value(0));
    }

    private List<Object> awaitNotices(Owner owner, int expected) throws Exception {
        List<Object> notices = List.of();
        for (var attempt = 0; attempt < 50; attempt++) {
            processor.drain(owner.businessId());
            var body = mvc.perform(get("/api/v1/businesses/{id}/automation-notices", owner.businessId()).cookie(owner.session()))
                    .andReturn().getResponse().getContentAsString();
            notices = JsonPath.read(body, "$");
            if (notices.size() >= expected) {
                return notices;
            }
            Thread.sleep(100);
        }
        return notices;
    }

    private record Product(String id, String presentationId) {}

    private Product product(Owner owner, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Producto %s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(UUID.randomUUID().toString().substring(0, 8), priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":10000}".formatted(id, branch(owner))))
                .andExpect(status().isCreated());
        return new Product(id, JsonPath.read(detail, "$.presentations[0].id"));
    }

    private void sell(Owner owner, Product product, int priceCents) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":%d}]}"
                                .formatted(branch(owner), product.id(), product.presentationId(), priceCents)))
                .andExpect(status().isCreated());
    }
}
