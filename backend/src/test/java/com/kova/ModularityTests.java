package com.kova;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/** Fails the build if a module reaches into another module's internals or modules form a cycle. */
class ModularityTests {

    private final ApplicationModules modules = ApplicationModules.of(KovaApplication.class);

    @Test
    void verifiesModuleBoundaries() {
        modules.verify();
    }

    @Test
    void writesModuleDocumentation() {
        // PlantUML diagrams + module canvases in target/spring-modulith-docs
        new Documenter(modules).writeDocumentation();
    }
}
