package com.businessplatform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Fails when the API changes without updating the contract the frontend is built from. */
class ApiContractTests extends PlatformIntegrationTest {

    private static final Path CONTRACT = Path.of("api", "openapi.json");
    // The browser API lives under /api/v1; the key-only public API under /api/public/v1.
    private static final String ROUTE_STYLE = "^/api/(public/)?v1(/([a-z]+(-[a-z]+)*|\\{[a-z]+([A-Z][a-z]+)*\\}))+$";

    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void publishContract(DynamicPropertyRegistry registry) {
        registry.add("springdoc.api-docs.enabled", () -> true);
    }

    @Test
    void theApiMatchesThePublishedContract() throws Exception {
        var current = currentContract();

        if (Boolean.getBoolean("updateContract")) {
            Files.createDirectories(CONTRACT.getParent());
            Files.writeString(CONTRACT, current, StandardCharsets.UTF_8);
            return;
        }

        assertThat(CONTRACT).as("Run: .\\maven.cmd test -Dtest=ApiContractTests -DupdateContract=true").exists();
        assertThat(Files.readString(CONTRACT, StandardCharsets.UTF_8))
                .as("The API changed. Run: .\\maven.cmd test -Dtest=ApiContractTests -DupdateContract=true")
                .isEqualTo(current);
    }

    @Test
    void everyRouteFollowsTheSameNamingRules() throws Exception {
        var routes = new ArrayList<String>();
        contractTree().get("paths").propertyNames().forEach(routes::add);

        assertThat(routes).isNotEmpty().allSatisfy(route -> assertThat(route).matches(ROUTE_STYLE));
    }

    @Test
    void theContractSaysWhichRoutesRequireASession() throws Exception {
        var contract = contractTree();

        assertThat(contract.get("security").toString()).contains("session");
        assertThat(contract.at("/paths/~1api~1v1~1me/get").has("security")).isFalse();
        assertThat(contract.at("/paths/~1api~1v1~1auth~1login/post/security").isEmpty()).isTrue();
        assertThat(contract.at("/paths/~1api~1v1~1auth~1login/post").has("security")).isTrue();
        assertThat(contract.at("/paths/~1api~1v1~1business-categories/get").has("security")).isTrue();
        assertThat(contract.at("/paths/~1api~1public~1v1~1products/get/security").toString()).contains("apiKey").doesNotContain("session");
    }

    @Test
    void theContractPublishesTheLimitNames() throws Exception {
        assertThat(contractTree().at("/components/schemas/LimitKey/enum").toString()).contains("DISCOUNT_PERCENT");
    }

    private String currentContract() throws Exception {
        return json.writerWithDefaultPrettyPrinter().writeValueAsString(contractTree()).replace("\r\n", "\n") + "\n";
    }

    private JsonNode contractTree() throws Exception {
        var body = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body);
    }
}
