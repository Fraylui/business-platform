package com.businessplatform.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.event.application.EventProcessor;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LiveChannelApiTests extends PlatformIntegrationTest {

    @Autowired
    EventProcessor processor;

    @Test
    void anOpenScreenHearsThatASaleHappenedWithoutItsAmounts() throws Exception {
        var owner = registerBusiness();
        var listening = mvc.perform(get("/api/v1/businesses/{id}/live", owner.businessId()).cookie(owner.session()))
                .andExpect(request().asyncStarted())
                .andReturn();

        sell(owner);
        String heard = "";
        for (var attempt = 0; attempt < 50 && !heard.contains("sale.completed"); attempt++) {
            processor.drain(owner.businessId());
            heard = listening.getResponse().getContentAsString();
            Thread.sleep(100);
        }
        assertThat(heard).contains("event:change").contains("sale.completed").doesNotContain("350");
    }

    @Test
    void onlyMembersMayListen() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var answer = mvc.perform(get("/api/v1/businesses/{id}/live", owner.businessId()).cookie(stranger.session())).andReturn();
        assertThat(answer.getResponse().getStatus()).isBetween(403, 404);
    }

    private void sell(Owner owner) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Pan","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":350}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":5000}".formatted(id, branch(owner))))
                .andExpect(status().isCreated());
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":350}]}"
                                .formatted(branch(owner), id, JsonPath.<String>read(detail, "$.presentations[0].id"))))
                .andExpect(status().isCreated());
    }
}
