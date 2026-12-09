package org.openl.rules.project.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;

/**
 * @author Yury Molchan
 */
class OpenApiGeneratorServiceClassTest {

    private static final Path RULES = Path.of("test-resources/functionality/annotation_template_abstract/Main.xlsx");

    @TempDir
    Path project;

    @Test
    void namesAServiceClassThatIsNoInterface() {
        var e = assertThrows(OpenApiGenerationException.class, () -> generate("java.lang.String"));

        assertEquals("Interface is expected for service class 'java.lang.String', but class is found.",
                e.getMessage());
    }

    @Test
    void namesAServiceClassThatIsNotFound() {
        var e = assertThrows(OpenApiGenerationException.class, () -> generate("org.openl.Missing"));

        assertEquals("An error is occurred during loading a service class 'org.openl.Missing'. org.openl.Missing",
                e.getMessage());
    }

    private void generate(String serviceClass) throws Exception {
        writeProject(serviceClass);
        var builder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>();
        builder.setExecutionMode(true);
        builder.setProject(project.toString());
        var factory = builder.build();
        OpenApiGenerator.builder(factory.getProjectDescriptor(), factory.getRulesInstantiationStrategy())
                .generator()
                .generate();
    }

    private void writeProject(String serviceClass) throws IOException {
        Files.copy(RULES, project.resolve("Main.xlsx"));
        Files.writeString(project.resolve("rules-deploy.xml"), """
                <rules-deploy>
                    <isProvideRuntimeContext>false</isProvideRuntimeContext>
                    <serviceClass>%s</serviceClass>
                </rules-deploy>
                """.formatted(serviceClass));
    }
}
