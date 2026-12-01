package com.businessplatform.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class DiningTableApiTests extends PlatformIntegrationTest {

    private static final String TABLES = "/api/v1/businesses/{id}/branches/{b}/tables";

    @Autowired
    private TenancyService tenancy;

    private Owner restaurant() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update("INSERT INTO business_capability (capability) VALUES ('TABLE_SERVICE') ON CONFLICT DO NOTHING");
        return owner;
    }

    private ResultActions layout(Owner owner, String tables) throws Exception {
        return mvc.perform(signed(put(TABLES, owner.businessId(), branch(owner)), owner.session()).content("{\"tables\":[%s]}".formatted(tables)));
    }

    @Test
    void sixTablesByDefault() throws Exception {
        var owner = restaurant();
        mvc.perform(get(TABLES, owner.businessId(), branch(owner)).cookie(worker(owner, "WAITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].name").value("Mesa 1"))
                .andExpect(jsonPath("$[5].name").value("Mesa 6"))
                .andExpect(jsonPath("$[0].status").value("FREE"));
        // Looking again does not add six more.
        mvc.perform(get(TABLES, owner.businessId(), branch(owner)).cookie(owner.session())).andExpect(jsonPath("$.length()").value(6));
    }

    @Test
    void theLayoutRenamesReordersAndRemoves() throws Exception {
        var owner = restaurant();
        var listed = mvc.perform(get(TABLES, owner.businessId(), branch(owner)).cookie(owner.session())).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(listed, "$[*].id");
        // Mesa 2 and Mesa 1 swap names, a terrace is added and the other four go away.
        layout(owner, "{\"id\":\"%s\",\"name\":\"Mesa 1\"},{\"id\":\"%s\",\"name\":\"Mesa 2\"},{\"name\":\" Terraza 1 \"}".formatted(ids.get(1), ids.get(0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(ids.get(1)))
                .andExpect(jsonPath("$[0].name").value("Mesa 1"))
                .andExpect(jsonPath("$[2].name").value("Terraza 1"));
    }

    @Test
    void namesAreUniquePerBranch() throws Exception {
        var owner = restaurant();
        layout(owner, "{\"name\":\"Barra\"},{\"name\":\"barra\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TABLE_NAME_TAKEN"));
        layout(owner, "{\"name\":\"  \"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TABLE_NAME_INVALID"));
    }

    @Test
    void atMostSixtyTables() throws Exception {
        var owner = restaurant();
        var sixtyOne = IntStream.rangeClosed(1, 61).mapToObj(number -> "{\"name\":\"M%d\"}".formatted(number)).collect(Collectors.joining(","));
        layout(owner, sixtyOne).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOO_MANY_TABLES"));
    }

    @Test
    void onlyWhoConfiguresLaysOutTheTables() throws Exception {
        var owner = restaurant();
        mvc.perform(signed(put(TABLES, owner.businessId(), branch(owner)), worker(owner, "WAITER")).content("{\"tables\":[{\"name\":\"Barra\"}]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void otherBranchTablesAreNotFound() throws Exception {
        var owner = restaurant();
        mvc.perform(get(TABLES, owner.businessId(), UUID.randomUUID()).cookie(owner.session())).andExpect(status().isNotFound());
        mvc.perform(get(TABLES, owner.businessId(), branch(owner)).cookie(worker(owner, "WAREHOUSE"))).andExpect(status().isNotFound());
    }

    @Test
    void notEnabledIsForbidden() throws Exception {
        var owner = registerBusiness();
        mvc.perform(get(TABLES, owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TABLES_NOT_ENABLED"));
    }
}
