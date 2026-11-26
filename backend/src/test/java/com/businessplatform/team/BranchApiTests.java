package com.businessplatform.team;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** A business adds and renames its branches, up to as many as it has contracted. */
class BranchApiTests extends PlatformIntegrationTest {

    @Autowired
    TenancyService tenancy;

    @Test
    void ownerAddsSecondBranchWithinLimit() throws Exception {
        var owner = registerBusiness();
        allow(owner, 2);

        add(owner, "  Mercado  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Mercado"))
                .andExpect(jsonPath("$.main").value(false));
        mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void branchOverLimitIsConflict() throws Exception {
        var owner = registerBusiness();

        add(owner, "Mercado")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BRANCH_LIMIT"))
                .andExpect(jsonPath("$.detail").value("Tu plan incluye 1 sucursal. Pide más a la plataforma."));
    }

    @Test
    void cashierCannotAddBranch() throws Exception {
        var owner = registerBusiness();
        allow(owner, 2);
        var cashier = worker(owner, "CASHIER");

        mvc.perform(signed(post("/api/v1/businesses/{id}/branches", owner.businessId()), cashier).content("{\"name\":\"Mercado\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void renameKeepsHistory() throws Exception {
        var owner = registerBusiness();
        var main = branch(owner);

        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}", owner.businessId(), main), owner.session()).content("{\"name\":\"Centro\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].id").value(main))
                .andExpect(jsonPath("$[0].name").value("Centro"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}", owner.businessId(), UUID.randomUUID()), owner.session()).content("{\"name\":\"X\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicateNameIsConflict() throws Exception {
        var owner = registerBusiness();
        allow(owner, 3);
        add(owner, "Mercado").andExpect(status().isCreated());

        add(owner, "mercado")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BRANCH_NAME_TAKEN"));
        add(owner, " ").andExpect(status().isBadRequest());
    }

    @Test
    void newBranchCanReceiveStock() throws Exception {
        var owner = registerBusiness();
        allow(owner, 2);
        String other = JsonPath.read(add(owner, "Mercado").andReturn().getResponse().getContentAsString(), "$.id");
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Clavos","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":500}]}
                                """))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":5000}".formatted(JsonPath.read(created, "$.id"), other)))
                .andExpect(status().isCreated());
    }

    private void allow(Owner owner, int branches) {
        tenancy.open(owner.businessId()).jdbc().update("UPDATE business_capacity SET branches = ?", branches);
    }

    private ResultActions add(Owner owner, String name) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/branches", owner.businessId()), owner.session()).content("{\"name\":\"%s\"}".formatted(name)));
    }
}
