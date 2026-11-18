package com.businessplatform;

import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Every failure must tell the client what happened in the same format. */
class ApiErrorFormatTests extends PlatformIntegrationTest {

    @Test
    void aMissingSessionUsesTheCommonFormat() throws Exception {
        expectProblem(mvc.perform(get("/api/v1/me")), 401, "UNAUTHENTICATED");
    }

    @Test
    void aForgedRequestUsesTheCommonFormat() throws Exception {
        var owner = registerBusiness();

        expectProblem(mvc.perform(post("/api/v1/auth/logout").cookie(owner.session())), 403, "CSRF_INVALID");
    }

    @Test
    void invalidDataNamesTheFieldsToFix() throws Exception {
        var response = mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"123\",\"password\":\"\"}"));

        expectProblem(response, 400, "REQUEST_INVALID").andExpect(jsonPath("$.fields", hasItems("password", "phone")));
    }

    @Test
    void unreadableDataUsesTheCommonFormat() throws Exception {
        var response = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"));

        expectProblem(response, 400, "REQUEST_INVALID");
    }

    @Test
    void anUnknownRouteUsesTheCommonFormat() throws Exception {
        var owner = registerBusiness();

        expectProblem(mvc.perform(get("/api/v1/does-not-exist").cookie(owner.session())), 404, "REQUEST_INVALID");
    }

    @Test
    void aWrongMethodUsesTheCommonFormat() throws Exception {
        var owner = registerBusiness();

        expectProblem(mvc.perform(signed(put("/api/v1/me"), owner.session())), 405, "REQUEST_INVALID");
    }

    @Test
    void aBusinessRuleUsesTheCommonFormat() throws Exception {
        var owner = registerBusiness();

        expectProblem(mvc.perform(get("/api/v1/businesses/{id}/access", UUID.randomUUID()).cookie(owner.session())), 404, "NOT_FOUND");
    }

    private static ResultActions expectProblem(ResultActions response, int status, String code) throws Exception {
        return response
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())))
                .andExpect(jsonPath("$.requestId", not(blankOrNullString())));
    }
}
