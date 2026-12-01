package com.businessplatform.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class CategoryApiTests extends PlatformIntegrationTest {


    @Test
    void anyoneCanReadTheCategoriesBeforeRegistering() throws Exception {
        mvc.perform(get("/api/v1/business-categories"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=3600, public"))
                .andExpect(jsonPath("$[?(@.code=='pharmacy')].name").value(hasItem("Botica o farmacia")))
                .andExpect(jsonPath("$[0].capabilities").doesNotExist());
    }

    @Test
    void aBusinessStartsWithTheAbilitiesOfEveryChosenCategory() throws Exception {
        var owner = register("[\"pharmacy\",\"phone-store\"]", null);

        capabilities(owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled", hasItems("EXPIRY_TRACKING", "PRESCRIPTIONS", "SERIAL_NUMBERS")))
                .andExpect(jsonPath("$.enabled", not(hasItem("VEHICLE_COMPATIBILITY"))));
    }

    @Test
    void eachFoodCategoryStartsWithWhatItUses() throws Exception {
        capabilities(register("[\"chicken-shop\"]", null))
                .andExpect(jsonPath("$.enabled", hasItems("TABLE_SERVICE", "TAKEAWAY_ORDERS", "KITCHEN_TICKET")))
                .andExpect(jsonPath("$.enabled", not(hasItem("COMBOS"))))
                .andExpect(jsonPath("$.enabled", not(hasItem("RECIPES"))));
        capabilities(register("[\"restaurant\"]", null)).andExpect(jsonPath("$.enabled", hasItems("TABLE_SERVICE", "COMBOS")));
        capabilities(register("[\"juice-bar\"]", null))
                .andExpect(jsonPath("$.enabled", hasItem("TAKEAWAY_ORDERS")))
                .andExpect(jsonPath("$.enabled", not(hasItem("TABLE_SERVICE"))));
    }

    @Test
    void aBusinessThatIsNotListedCanStillRegister() throws Exception {
        var owner = register("[]", "\"Venta de artesanías\"");

        capabilities(owner).andExpect(status().isOk()).andExpect(jsonPath("$.enabled", empty()));
    }

    @Test
    void anUnknownCategoryLeavesNoAccountBehind() throws Exception {
        var phone = nextPhone();

        registration(phone, "[\"unknown\"]", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("UNKNOWN_CATEGORY"));

        registration(phone, "[\"pharmacy\"]", null).andExpect(status().isCreated());
    }

    @Test
    void registeringRequiresSayingWhatTheBusinessDoes() throws Exception {
        registration(nextPhone(), "[]", "\"   \"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATEGORY_REQUIRED"));
    }

    @Test
    void theCategoryNeverLimitsWhatABusinessCanUse() throws Exception {
        var owner = register("[\"pharmacy\"]", null);

        change(owner.session(), owner.businessId(), "[\"VEHICLE_COMPATIBILITY\",\"SERVICES\"]").andExpect(status().isNoContent());

        capabilities(owner).andExpect(jsonPath("$.enabled", containsInAnyOrder("VEHICLE_COMPATIBILITY", "SERVICES")));
    }

    @Test
    void aWorkerWithoutPermissionCannotChangeTheAbilities() throws Exception {
        var owner = register("[\"pharmacy\"]", null);

        change(cashier(owner), owner.businessId(), "[\"SERVICES\"]").andExpect(status().isForbidden());
    }

    @Test
    void anotherBusinessLooksLikeItDoesNotExist() throws Exception {
        var owner = register("[\"pharmacy\"]", null);
        var stranger = register("[\"clothing\"]", null);

        change(stranger.session(), owner.businessId(), "[\"SERVICES\"]").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/capabilities", owner.businessId()).cookie(stranger.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void anUnknownAbilityIsRejected() throws Exception {
        var owner = register("[\"pharmacy\"]", null);

        change(owner.session(), owner.businessId(), "[\"FLYING\"]").andExpect(status().isBadRequest());
    }

    @Test
    void aBusinessStartsWithThePlatformColorAndTheOwnerCanChooseItsOwn() throws Exception {
        var owner = register("[\"pharmacy\"]", null);

        appearance(owner.session(), owner.businessId()).andExpect(status().isOk()).andExpect(jsonPath("$.accent").value("PLATFORM"));
        changeAppearance(owner.session(), owner.businessId(), "TEAL").andExpect(status().isNoContent());

        appearance(owner.session(), owner.businessId()).andExpect(jsonPath("$.accent").value("TEAL"));
    }

    @Test
    void everyoneInTheBusinessSeesItsColorButOnlyWhoConfiguresCanChangeIt() throws Exception {
        var owner = register("[\"pharmacy\"]", null);
        changeAppearance(owner.session(), owner.businessId(), "BLUE").andExpect(status().isNoContent());
        var cashier = cashier(owner);

        appearance(cashier, owner.businessId()).andExpect(status().isOk()).andExpect(jsonPath("$.accent").value("BLUE"));
        changeAppearance(cashier, owner.businessId(), "ROSE").andExpect(status().isForbidden());
    }

    @Test
    void anotherBusinessCannotSeeOrChangeTheColor() throws Exception {
        var owner = register("[\"pharmacy\"]", null);
        var stranger = register("[\"clothing\"]", null);

        appearance(stranger.session(), owner.businessId()).andExpect(status().isNotFound());
        changeAppearance(stranger.session(), owner.businessId(), "ROSE").andExpect(status().isNotFound());
    }

    @Test
    void onlyTheOfferedColorsAreAccepted() throws Exception {
        var owner = register("[\"pharmacy\"]", null);

        changeAppearance(owner.session(), owner.businessId(), "#ff0000").andExpect(status().isBadRequest());
    }

    private Owner register(String categories, String other) throws Exception {
        var phone = nextPhone();
        return ownerFrom(registration(phone, categories, other).andExpect(status().isCreated()).andReturn(), phone);
    }

    private ResultActions registration(String phone, String categories, String other) throws Exception {
        var body = """
                {"tradeName":"Negocio de prueba","districtCode":"050101","categoryCodes":%s,"otherActivity":%s,
                 "ownerFirstNames":"Ana María","ownerPaternalSurname":"Quispe","ownerMaternalSurname":"Rojas",
                 "phone":"%s","password":"%s"}
                """.formatted(categories, other, phone, PASSWORD);
        return mvc.perform(post("/api/v1/onboarding/businesses").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions capabilities(Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/capabilities", owner.businessId()).cookie(owner.session()));
    }

    private ResultActions change(Cookie session, UUID businessId, String enabled) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", businessId), session)
                .content("{\"enabled\":%s}".formatted(enabled)));
    }

    private ResultActions appearance(Cookie session, UUID businessId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/appearance", businessId).cookie(session));
    }

    private ResultActions changeAppearance(Cookie session, UUID businessId, String accent) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/appearance", businessId), session)
                .content("{\"accent\":\"%s\"}".formatted(accent)));
    }

    private Cookie cashier(Owner owner) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var roleId = JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='CASHIER')].id").getFirst();
        var phone = nextPhone();
        var body = """
                {"firstNames":"Luis Alberto","paternalSurname":"Tineo","maternalSurname":"Cárdenas",
                 "phone":"%s","roleId":"%s","branchIds":[]}
                """.formatted(phone, roleId);
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        assertThat(temporary).isNotBlank();
        var session = login(phone, temporary);
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temporary, NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        return session;
    }
}
