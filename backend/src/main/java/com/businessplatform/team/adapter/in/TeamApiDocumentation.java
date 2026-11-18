package com.businessplatform.team.adapter.in;

import com.businessplatform.team.LimitKey;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.Arrays;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Publishes the limit names, which JSON maps cannot describe on their own. */
@Configuration(proxyBeanMethods = false)
class TeamApiDocumentation {

    @Bean
    OpenApiCustomizer limitNamesArePublished() {
        return openApi -> {
            var names = new StringSchema();
            Arrays.stream(LimitKey.values()).map(LimitKey::name).forEach(names::addEnumItem);
            openApi.getComponents().addSchemas("LimitKey", names);
        };
    }
}
