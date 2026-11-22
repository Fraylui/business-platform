package com.businessplatform.common;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Describes the API so the frontend is built against exactly what the backend offers. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

    private static final String SESSION = "session";
    private static final String API_KEY = "apiKey";
    private static final Set<String> NULLABLE_FIELDS = Set.of(
            "AddedStaff.temporaryPassword", "AssignmentView.branchId", "Me.confirmedEmail", "RoleView.templateCode");

    @Bean
    OpenAPI platformApi() {
        var session = new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.COOKIE).name("__Host-session");
        return new OpenAPI()
                .info(new Info().title("Business Platform API").version("v1"))
                .servers(List.of(new Server().url("/")))
                .components(new Components()
                        .addSecuritySchemes(SESSION, session)
                        .addSecuritySchemes(API_KEY, new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").description("dk_…")))
                .addSecurityItem(new SecurityRequirement().addList(SESSION));
    }

    /** The public API opens with a key, never with the session cookie. */
    @Bean
    OpenApiCustomizer publicRoutesUseKeys() {
        return openApi -> openApi.getPaths().forEach((route, path) -> {
            if (route.startsWith("/api/public/")) {
                path.readOperations().forEach(operation -> operation.setSecurity(List.of(new SecurityRequirement().addList(API_KEY))));
            }
        });
    }

    /** Responses always include every field, so clients never have to guess which ones exist. */
    @Bean
    OpenApiCustomizer responseFieldsAreAlwaysPresent() {
        return openApi -> {
            var schemas = openApi.getComponents().getSchemas();
            var requestSchemas = requestSchemas(openApi, schemas);
            schemas.forEach((name, schema) -> {
                if (requestSchemas.contains(name) || schema.getProperties() == null) {
                    return;
                }
                schema.setRequired(new ArrayList<>(new TreeSet<String>(schema.getProperties().keySet())));
                schema.getProperties().forEach((field, property) -> {
                    if (NULLABLE_FIELDS.contains(name + "." + field)) {
                        ((Schema<?>) property).addType("null");
                    }
                });
            });
        };
    }

    private static Set<String> requestSchemas(OpenAPI openApi, Map<String, Schema> schemas) {
        var names = new HashSet<String>();
        openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
            if (operation.getRequestBody() != null) {
                operation.getRequestBody().getContent().values().forEach(media -> collect(media.getSchema(), schemas, names));
            }
        }));
        return names;
    }

    private static void collect(Schema<?> schema, Map<String, Schema> schemas, Set<String> names) {
        if (schema == null) {
            return;
        }
        if (schema.get$ref() != null) {
            var name = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
            if (names.add(name)) {
                collect(schemas.get(name), schemas, names);
            }
            return;
        }
        collect(schema.getItems(), schemas, names);
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(property -> collect((Schema<?>) property, schemas, names));
        }
    }
}
