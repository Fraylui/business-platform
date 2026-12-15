package com.businessplatform.sales;

import static org.assertj.core.api.Assertions.assertThat;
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

class ComboApiTests extends PlatformIntegrationTest {

    @Autowired
    private TenancyService tenancy;

    /** A lunch menu at S/ 12.00: soup or salad, then stew or fish. */
    private record Menu(Owner owner, String menu, String soup, String salad, String stew, String fish) {}

    private Menu menu() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update(
                "INSERT INTO business_capability (capability) VALUES ('COMBOS'), ('TAKEAWAY_ORDERS'), ('SERVICES') ON CONFLICT DO NOTHING");
        var menu = product(owner, "SERVICE", "Menú del día", 1_200);
        var soup = product(owner, "PRODUCT", "Sopa de casa", 400);
        var salad = product(owner, "PRODUCT", "Ensalada fresca", 400);
        var stew = product(owner, "PRODUCT", "Estofado", 900);
        var fish = product(owner, "PRODUCT", "Pescado frito", 1_000);
        for (var dish : new String[] {soup, salad, stew, fish}) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":20000,\"totalCostCents\":20000}"
                                    .formatted(dish, branch(owner))))
                    .andExpect(status().isCreated());
        }
        return new Menu(owner, menu, soup, salad, stew, fish);
    }

    private ResultActions saveCombo(Menu menu, String productId, String groups) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/combo", menu.owner().businessId(), productId), menu.owner().session())
                .content("{\"groups\":[%s]}".formatted(groups)));
    }

    private String groups(Menu menu) {
        return "{\"name\":\"Entrada\",\"required\":true,\"optionIds\":[\"%s\",\"%s\"]},{\"name\":\"Segundo\",\"required\":true,\"optionIds\":[\"%s\",\"%s\"]}"
                .formatted(menu.soup(), menu.salad(), menu.stew(), menu.fish());
    }

    @Test
    void aMenuIsChargedAtItsPriceAndEachChoiceTakesItsOwnStock() throws Exception {
        var menu = menu();
        saveCombo(menu, menu.menu(), groups(menu))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups.length()").value(2))
                .andExpect(jsonPath("$.groups[1].options[1].name").value("Pescado frito"));
        var opened = mvc.perform(signed(post("/api/v1/businesses/{id}/orders", menu.owner().businessId()), menu.owner().session())
                        .content("{\"branchId\":\"%s\",\"takeaway\":true}".formatted(branch(menu.owner()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var orderId = JsonPath.<String>read(opened, "$.id");
        var round = "/api/v1/businesses/{id}/orders/{o}/rounds";
        mvc.perform(signed(post(round, menu.owner().businessId(), orderId), menu.owner().session())
                        .content("{\"lines\":[{\"productId\":\"%s\",\"quantity\":2000,\"choices\":[\"%s\"]}]}".formatted(menu.menu(), menu.soup())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMBO_CHOICE_MISSING"));
        mvc.perform(signed(post(round, menu.owner().businessId(), orderId), menu.owner().session())
                        .content("{\"lines\":[{\"productId\":\"%s\",\"quantity\":2000,\"choices\":[\"%s\",\"%s\"]}]}".formatted(menu.menu(), menu.soup(), menu.fish())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(3))
                .andExpect(jsonPath("$.lines[1].unitPriceCents").value(0))
                .andExpect(jsonPath("$.lines[1].parentLineId").value(JsonPath.<String>read(
                        mvc.perform(get("/api/v1/businesses/{id}/orders/{o}", menu.owner().businessId(), orderId).cookie(menu.owner().session()))
                                .andReturn().getResponse().getContentAsString(), "$.lines[0].id")))
                .andExpect(jsonPath("$.openTotalCents").value(2_400));

        var charged = mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/charge", menu.owner().businessId(), orderId), menu.owner().session())
                        .content("{\"payment\":{\"method\":\"CASH\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sale.totalCents").value(2_400))
                .andExpect(jsonPath("$.sale.lines.length()").value(1))
                .andExpect(jsonPath("$.order.status").value("CLOSED"))
                .andReturn().getResponse().getContentAsString();
        var saleId = JsonPath.<String>read(charged, "$.sale.id");
        var menuCost = tenancy.open(menu.owner().businessId()).jdbc()
                .queryForObject("SELECT cost_cents FROM sale_line WHERE sale_id = ?::uuid", Long.class, saleId);
        assertThat(menuCost).as("two soups and two fried fish at S/ 10 each").isEqualTo(4_000L);
        stock(menu, menu.soup()).andExpect(jsonPath("$.stock").value(18_000));
        stock(menu, menu.fish()).andExpect(jsonPath("$.stock").value(18_000));
        stock(menu, menu.stew()).andExpect(jsonPath("$.stock").value(20_000));
    }

    @Test
    void aMenuIsAServiceAndHoldsNoOtherMenu() throws Exception {
        var menu = menu();
        var plate = product(menu.owner(), "PRODUCT", "Plato del día", 1_000);
        saveCombo(menu, plate, groups(menu)).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMBO_MUST_BE_SERVICE"));
        saveCombo(menu, menu.menu(), groups(menu)).andExpect(status().isOk());
        var other = product(menu.owner(), "SERVICE", "Menú ejecutivo", 1_800);
        saveCombo(menu, other, "{\"name\":\"Plato\",\"required\":true,\"optionIds\":[\"%s\"]}".formatted(menu.menu()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMBO_NESTED"));
        saveCombo(menu, menu.menu(), "{\"name\":\"Entrada\",\"required\":true,\"optionIds\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GROUP_OPTIONS_INVALID"));
    }

    private ResultActions stock(Menu menu, String productId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", menu.owner().businessId(), productId).cookie(menu.owner().session()));
    }

    private String product(Owner owner, String kind, String name, long priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"%s","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(kind, name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }
}
