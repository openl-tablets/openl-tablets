package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.dependency.CompiledDependency;
import org.openl.dependency.DependencyReference;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;
import org.openl.rules.table.xls.XlsUrlParser;

/** What a compiled module keeps about the {@code dependency} rows of its Environment tables. */
class DependencyReferencesTest {

    private static List<DependencyReference> referencesOfMain(boolean executionMode) throws Exception {
        var factory = new SimpleProjectEngineFactoryBuilder<>()
                .setProject(Path.of("test-resources/dependencies/test2/module").toString())
                .setExecutionMode(executionMode)
                .build();
        var project = (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClassWithErrors();
        return project.getDependencies()
                .stream()
                .filter(module -> module.getDependency().getNode().getIdentifier().endsWith("/main"))
                .map(CompiledDependency::getCompiledOpenClass)
                .map(module -> (XlsModuleOpenClass) module.getOpenClassWithErrors())
                .findFirst()
                .orElseThrow()
                .getDependencyReferences();
    }

    @Test
    void keepsTheCellAndTheModuleOfEachRow() throws Exception {
        var references = referencesOfMain(false);

        assertEquals(List.of("dependency1", "dependency2"),
                references.stream().map(reference -> reference.node().getIdentifier()).toList());
        references.forEach(reference -> {
            var found = reference.modules().iterator().next().getNode().getIdentifier();
            assertTrue(found.endsWith("/" + reference.node().getIdentifier()), found);
            assertEquals("main.xls", new XlsUrlParser(reference.node().getModule().getUri()).getWbName());
        });
    }

    /** OpenL Rule Services never asks for the rows, so they do not stay in memory there. */
    @Test
    void keepsNothingInTheExecutionMode() throws Exception {
        assertTrue(referencesOfMain(true).isEmpty());
    }
}
