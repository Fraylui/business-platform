package com.businessplatform.apikey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ApiKeysApiTests extends PlatformIntegrationTest {

    @Test
    void anAccountantsKeyReadsProductsWithoutCostsUntilItIsRevoked() throws Exception {
        var owner = registerBusiness();
        product(owner, "Arroz Costeño 5 kg", 2450, 1600);
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/api-keys", owner.businessId()), owner.session())
                        .content("{\"name\":\"Contabilidad\",\"scopes\":[\"PRODUCTS_READ\"]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var key = JsonPath.<String>read(created, "$.secret");
        var keyId = JsonPath.<String>read(created, "$.key.id");
        assertThat(key).matches("dk_[a-z0-9]{8}_[A-Za-z0-9_-]{43}");

        var products = mvc.perform(get("/api/public/v1/products").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Arroz Costeño 5 kg"))
                .andReturn().getResponse().getContentAsString();
        assertThat(products).doesNotContain("1600").doesNotContain("16000");

        // The list never shows the key again, and notes that it was used.
        mvc.perform(get("/api/v1/businesses/{id}/api-keys", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].secret").doesNotExist())
                .andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty());

        // A scope it was not given, writing, and a session cookie on the public door are all refused.
        mvc.perform(get("/api/public/v1/branches").header("Authorization", "Bearer " + key)).andExpect(status().isForbidden());
        mvc.perform(post("/api/public/v1/products").header("Authorization", "Bearer " + key)).andExpect(status().isForbidden());
        mvc.perform(get("/api/public/v1/products").cookie(owner.session())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/public/v1/products").header("Authorization", "Bearer " + key.substring(0, key.length() - 1) + "x")).andExpect(status().isUnauthorized());

        mvc.perform(signed(delete("/api/v1/businesses/{id}/api-keys/{k}", owner.businessId(), keyId), owner.session())).andExpect(status().isNoContent());
        mvc.perform(get("/api/public/v1/products").header("Authorization", "Bearer " + key)).andExpect(status().isUnauthorized());
    }

    @Test
    void aSalesKeyReadsTheDayOfItsOwnBusinessOnly() throws Exception {
        var owner = registerBusiness();
        var other = registerBusiness();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/api-keys", owner.businessId()), owner.session())
                        .content("{\"name\":\"Mi contador\",\"scopes\":[\"SALES_READ\"]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var key = JsonPath.<String>read(created, "$.secret");

        mvc.perform(get("/api/public/v1/branches").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(branch(owner)));
        mvc.perform(get("/api/public/v1/branches/{b}/sales", branch(owner)).header("Authorization", "Bearer " + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sales").isArray());
        mvc.perform(get("/api/public/v1/branches/{b}/sales", branch(other)).header("Authorization", "Bearer " + key))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/public/v1/products").header("Authorization", "Bearer " + key)).andExpect(status().isForbidden());

        var cashier = worker(owner, "CASHIER");
        mvc.perform(signed(post("/api/v1/businesses/{id}/api-keys", owner.businessId()), cashier)
                        .content("{\"name\":\"Mía\",\"scopes\":[\"SALES_READ\"]}"))
                .andExpect(status().isForbidden());
    }

    private void product(Owner owner, String name, int priceCents, int unitCostCents) throws Exception {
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
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":%d}"
                                .formatted(id, branch(owner), unitCostCents * 10)))
                .andExpect(status().isCreated());
    }
}
