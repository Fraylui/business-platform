package com.businessplatform.category.adapter.out;

import com.businessplatform.category.application.port.CategorySource;
import com.businessplatform.category.domain.BusinessCapability;
import com.businessplatform.category.domain.BusinessCategory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Reads one file per category, so adding a category means adding one file. */
@Component
class JsonCategoryFiles implements CategorySource {

    private static final JsonMapper STRICT_JSON =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    private final String location;

    JsonCategoryFiles(@Value("${platform.categories.location:classpath:business-categories/*.json}") String location) {
        this.location = location;
    }

    record CategoryFile(String code, String group, String name, List<String> keywords, Set<BusinessCapability> capabilities) {}

    @Override
    public List<BusinessCategory> load() {
        var categories = new ArrayList<BusinessCategory>();
        for (var resource : resources()) {
            categories.add(read(resource));
        }
        return categories;
    }

    private Resource[] resources() {
        try {
            return new PathMatchingResourcePatternResolver().getResources(location);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not list the business categories in " + location, exception);
        }
    }

    private static BusinessCategory read(Resource resource) {
        var fileName = resource.getFilename();
        try (var content = resource.getInputStream()) {
            var file = STRICT_JSON.readValue(content, CategoryFile.class);
            if (!(file.code() + ".json").equals(fileName)) {
                throw new IllegalArgumentException("The file name must match the category code");
            }
            return new BusinessCategory(file.code(), file.group(), file.name(), file.keywords(), file.capabilities());
        } catch (IOException | JacksonException | IllegalArgumentException exception) {
            throw new IllegalStateException("Invalid business category file: " + fileName, exception);
        }
    }
}
