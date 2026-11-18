package com.businessplatform;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularStructureTests {

    @Test
    void modulesRespectTheirBoundaries() {
        ApplicationModules.of(PlatformApplication.class).verify();
    }
}
