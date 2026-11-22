package com.businessplatform.fields;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CustomFieldsApiTests extends PlatformIntegrationTest {

    @Test
    void aBoutiqueAddsASeasonAndEachProductKeepsItsOwn() throws Exception {
        var owner = registerBusiness();
        var fields = mvc.perform(signed(post("/api/v1/businesses/{id}/custom-fields/products", owner.businessId()), owner.session())
                        .content("""
                                {"label":"Temporada","type":"CHOICE","options":["Verano","Invierno","verano"],"required":false}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].options.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        var season = JsonPath.<String>read(fields, "$[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/custom-fields/products", owner.businessId()), owner.session())
                        .content("{\"label\":\"temporada\",\"type\":\"TEXT\",\"required\":false}"))
                .andExpect(status().isConflict());

        var product = product(owner);
        mvc.perform(signed(put("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), product), owner.session())
                        .content("{\"values\":{\"%s\":\"invierno\"}}".formatted(season)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.values['%s']".formatted(season)).value("Invierno"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), product), owner.session())
                        .content("{\"values\":{\"%s\":\"Otoño\"}}".formatted(season)))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(signed(put("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), product), owner.session())
                        .content("{\"values\":{\"%s\":\"x\"}}".formatted(UUID.randomUUID())))
                .andExpect(status().isUnprocessableContent());

        // Archived, the value stays saved and is simply not shown; restored, it is back.
        mvc.perform(signed(put("/api/v1/businesses/{id}/custom-fields/products/{f}/archived", owner.businessId(), season), owner.session())
                        .content("{\"archived\":true}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), product).cookie(owner.session()))
                .andExpect(jsonPath("$.fields.length()").value(0));
        mvc.perform(signed(put("/api/v1/businesses/{id}/custom-fields/products/{f}/archived", owner.businessId(), season), owner.session())
                        .content("{\"archived\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), product).cookie(owner.session()))
                .andExpect(jsonPath("$.values['%s']".formatted(season)).value("Invierno"));
    }

    @Test
    void requiredFieldsAndPermissionsAreEnforced() throws Exception {
        var owner = registerBusiness();
        var fields = mvc.perform(signed(post("/api/v1/businesses/{id}/custom-fields/products", owner.businessId()), owner.session())
                        .content("{\"label\":\"Laboratorio\",\"type\":\"TEXT\",\"required\":true}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var lab = JsonPath.<String>read(fields, "$[0].id");
        var product = product(owner);
        mvc.perform(signed(put("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), product), owner.session())
                        .content("{\"values\":{\"%s\":\"  \"}}".formatted(lab)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Completa: Laboratorio."));

        var cashier = worker(owner, "CASHIER");
        mvc.perform(signed(post("/api/v1/businesses/{id}/custom-fields/products", owner.businessId()), cashier)
                        .content("{\"label\":\"Otro\",\"type\":\"TEXT\",\"required\":false}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/custom-values/products/{p}", owner.businessId(), UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    private String product(Owner owner) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Casaca","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":9000}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }
}
