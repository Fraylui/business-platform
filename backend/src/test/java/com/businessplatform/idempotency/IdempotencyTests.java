package com.businessplatform.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class IdempotencyTests extends PlatformIntegrationTest {

    private static final String KEY_HEADER = "Idempotency-Key";

    @Test
    void repeatingARequestReturnsTheFirstResult() throws Exception {
        var owner = registerBusiness();
        var key = newKey();

        var first = createRole(owner, key, "Vendedor").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var second = createRole(owner, key, "Vendedor").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(second, "$.id")).isEqualTo(JsonPath.<String>read(first, "$.id"));
        assertThat(rolesNamed(owner, "Vendedor")).hasSize(1);
    }

    @Test
    void aKeyCannotBeReusedWithDifferentData() throws Exception {
        var owner = registerBusiness();
        var key = newKey();
        createRole(owner, key, "Vendedor").andExpect(status().isCreated());

        createRole(owner, key, "Repartidor")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(rolesNamed(owner, "Repartidor")).isEmpty();
    }

    @Test
    void simultaneousRepeatsRunTheOperationOnce() throws Exception {
        var owner = registerBusiness();
        var key = newKey();
        var requests = new ArrayList<Callable<String>>();
        for (var index = 0; index < 6; index++) {
            requests.add(() -> createRole(owner, key, "Cobrador").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        }

        var ids = new HashSet<String>();
        try (var executor = Executors.newFixedThreadPool(6)) {
            for (var result : executor.invokeAll(requests)) {
                ids.add(JsonPath.read(result.get(), "$.id"));
            }
        }

        assertThat(ids).hasSize(1);
        assertThat(rolesNamed(owner, "Cobrador")).hasSize(1);
    }

    @Test
    void aFailedOperationDoesNotConsumeTheKey() throws Exception {
        var owner = registerBusiness();
        createRole(owner, newKey(), "Vendedor").andExpect(status().isCreated());
        var key = newKey();

        createRole(owner, key, "Vendedor").andExpect(status().isConflict());
        mvcDeleteRole(owner, "Vendedor");

        createRole(owner, key, "Vendedor").andExpect(status().isCreated());
    }

    @Test
    void differentPeopleCanUseTheSameKeyInDifferentBusinesses() throws Exception {
        var first = registerBusiness();
        var second = registerBusiness();
        var key = newKey();

        createRole(first, key, "Vendedor").andExpect(status().isCreated());
        createRole(second, key, "Vendedor").andExpect(status().isCreated());
    }

    @Test
    void anUnsafeKeyIsRejected() throws Exception {
        var owner = registerBusiness();

        createRole(owner, "corta", "Vendedor")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));
    }

    @Test
    void requestsWithoutAKeyKeepWorking() throws Exception {
        var owner = registerBusiness();

        mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session()).content(role("Vendedor")))
                .andExpect(status().isCreated());
    }

    private ResultActions createRole(Owner owner, String key, String name) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session())
                .header(KEY_HEADER, key)
                .content(role(name)));
    }

    private void mvcDeleteRole(Owner owner, String name) throws Exception {
        var roleId = rolesNamed(owner, name).getFirst();
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                                "/api/v1/businesses/{id}/roles/{role}", owner.businessId(), roleId),
                        owner.session()))
                .andExpect(status().isNoContent());
    }

    private List<String> rolesNamed(Owner owner, String name) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(roles, "$[?(@.name=='%s')].id".formatted(name));
    }

    private static String role(String name) {
        return "{\"name\":\"%s\",\"permissions\":[{\"permission\":\"SALES_SELL\",\"scope\":\"ALL\"}],\"limits\":{}}".formatted(name);
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
