package com.businessplatform.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class FoodSettingsApiTests extends PlatformIntegrationTest {

    private static final String SETTINGS = "/api/v1/businesses/{id}/food-settings";

    @Autowired
    private TenancyService tenancy;

    private Owner restaurant() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update("INSERT INTO business_capability (capability) VALUES ('TABLE_SERVICE') ON CONFLICT DO NOTHING");
        return owner;
    }

    @Test
    void defaultsServeWithoutTouching() throws Exception {
        var owner = restaurant();
        mvc.perform(get(SETTINGS, owner.businessId()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockMoment").value("ON_CHARGE"))
                .andExpect(jsonPath("$.splitBill").value(true))
                .andExpect(jsonPath("$.openOrdersAtClose").value("WARN"))
                .andExpect(jsonPath("$.takeawayName").value("OPTIONAL"));
    }

    @Test
    void onlyConfiguratorChangesSettings() throws Exception {
        var owner = restaurant();
        var body = "{\"stockMoment\":\"ON_KITCHEN\",\"splitBill\":false,\"openOrdersAtClose\":\"BLOCK\",\"takeawayName\":\"ALWAYS\"}";
        mvc.perform(signed(put(SETTINGS, owner.businessId()), worker(owner, "WAITER")).content(body)).andExpect(status().isForbidden());
        mvc.perform(signed(put(SETTINGS, owner.businessId()), owner.session()).content(body)).andExpect(status().isOk());
        mvc.perform(get(SETTINGS, owner.businessId()).cookie(worker(owner, "KITCHEN")))
                .andExpect(jsonPath("$.stockMoment").value("ON_KITCHEN"))
                .andExpect(jsonPath("$.splitBill").value(false))
                .andExpect(jsonPath("$.takeawayName").value("ALWAYS"));
        mvc.perform(signed(put(SETTINGS, owner.businessId()), owner.session()).content("{\"splitBill\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FOOD_SETTINGS_INCOMPLETE"));
    }

    @Test
    void aBusinessWithoutFoodDoesNotSeeTheSettings() throws Exception {
        var owner = registerBusiness();
        mvc.perform(get(SETTINGS, owner.businessId()).cookie(owner.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FOOD_NOT_ENABLED"));
    }
}
