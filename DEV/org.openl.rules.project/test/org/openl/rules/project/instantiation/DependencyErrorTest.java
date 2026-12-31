package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;

class DependencyErrorTest {

    private static final String WORKSPACE = "test-resources/EPBDS-8244";

    /** The project calls a SmartRules table of another project by the name of its module. The table has an error. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void errorOfCalledTableReachesProject(boolean executionMode) throws Exception {
        var factory = new SimpleProjectEngineFactoryBuilder<>()
                .setWorkspace(WORKSPACE)
                .setProject(WORKSPACE + "/P1")
                .setExecutionMode(executionMode)
                .build();

        assertTrue(factory.getCompiledOpenClass().hasErrors());
    }
}
