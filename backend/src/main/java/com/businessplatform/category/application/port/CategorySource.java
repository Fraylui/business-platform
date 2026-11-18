package com.businessplatform.category.application.port;

import com.businessplatform.category.domain.BusinessCategory;
import java.util.List;

/** Where the published categories come from. */
public interface CategorySource {

    List<BusinessCategory> load();
}
