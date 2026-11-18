package com.businessplatform.security;

import io.swagger.v3.oas.models.Operation;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Keeps the published contract aligned with the routes that really work without a session. */
@Configuration(proxyBeanMethods = false)
class PublicApiDocumentation {

    @Bean
    OpenApiCustomizer publicRoutesNeedNoSession() {
        return openApi -> {
            for (var path : PublicActions.PATHS) {
                markPublic(openApi.getPaths().get(path).getPost());
            }
            for (var path : PublicActions.READS) {
                markPublic(openApi.getPaths().get(path).getGet());
            }
        };
    }

    private static void markPublic(Operation operation) {
        operation.setSecurity(List.of());
    }
}
