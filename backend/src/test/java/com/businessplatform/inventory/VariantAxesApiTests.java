package com.businessplatform.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VariantAxesApiTests extends PlatformIntegrationTest {

    @Test
    void aGarmentBySizeAndColorReachesTheCounterWithItsAxes() throws Exception {
        var owner = registerBusiness();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Polo básico","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "variantAxes":["Talla","Color"],
                                 "variants":[{"values":["S","Negro"]},{"values":["M","Negro"]},{"values":["M","Blanco"],"barcode":"POLO-M-BL"}],
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":3500}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantAxes[0]").value("Talla"))
                .andExpect(jsonPath("$.variants.length()").value(3))
                .andExpect(jsonPath("$.variants[2].name").value("M · Blanco"))
                .andExpect(jsonPath("$.variants[2].values[1]").value("Blanco"))
                .andExpect(jsonPath("$.variants[2].barcode").value("POLO-M-BL"));

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), branch(owner)).param("search", "polo").cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].variantAxes[1]").value("Color"))
                .andExpect(jsonPath("$.items[0].variants[0].values[0]").value("S"));

        mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Polo raro","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "variantAxes":["Talla","Color"],"variants":[{"values":["S"]}],
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":3500}]}
                                """))
                .andExpect(status().isUnprocessableContent());
    }
}
