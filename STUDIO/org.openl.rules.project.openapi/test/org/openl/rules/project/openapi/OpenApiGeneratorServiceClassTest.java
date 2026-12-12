package org.openl.rules.project.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
        var e = assertThrows(OpenApiGenerationException.class, () -> generate(serviceClass("java.lang.String")));

        assertEquals("Interface is expected for service class 'java.lang.String', but class is found.",
                e.getMessage());
    }

    @Test
    void namesAServiceClassThatIsNotFound() {
        var e = assertThrows(OpenApiGenerationException.class, () -> generate(serviceClass("org.openl.Missing")));

        assertEquals("An error is occurred during loading a service class 'org.openl.Missing'. org.openl.Missing",
                e.getMessage());
        assertInstanceOf(ClassNotFoundException.class, e.getCause());
    }

    @Test
    void namesAnAnnotationTemplateClassThatIsNotFound() {
        var e = assertThrows(OpenApiGenerationException.class,
                () -> generate("<annotationTemplateClassName>org.openl.Missing</annotationTemplateClassName>"));

        assertEquals("An error is occurred during loading or applying annotation template class 'org.openl.Missing'."
                + " org.openl.Missing", e.getMessage());
        assertInstanceOf(ClassNotFoundException.class, e.getCause());
    }

    @Test
    void namesAnAnnotationTemplateClassThatIsNeitherInterfaceNorAbstract() {
        var e = assertThrows(OpenApiGenerationException.class,
                () -> generate("<annotationTemplateClassName>java.lang.String</annotationTemplateClassName>"));

        assertEquals("Interface or abstract class is expected for annotation template class 'java.lang.String', but"
                + " class is found.", e.getMessage());
    }

    @Test
    void namesARootClassOfTheDataBindingThatIsNotFound() {
        var e = assertThrows(OpenApiGenerationException.class, () -> generate("""
                <configuration>
                    <entry>
                        <string>databinding.rootClassNames</string>
                        <string>org.openl.Missing</string>
                    </entry>
                </configuration>
                """));

        assertEquals("Class 'org.openl.Missing' is not found.", e.getMessage());
    }

    private static String serviceClass(String serviceClass) {
        return "<serviceClass>%s</serviceClass>".formatted(serviceClass);
    }

    private void generate(String settings) throws Exception {
        writeProject(settings);
        var builder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>();
        builder.setExecutionMode(true);
        builder.setProject(project.toString());
        var factory = builder.build();
        OpenApiGenerator.builder(factory.getProjectDescriptor(), factory.getRulesInstantiationStrategy())
                .generator()
                .generate();
    }

    private void writeProject(String settings) throws IOException {
        Files.copy(RULES, project.resolve("Main.xlsx"));
        Files.writeString(project.resolve("rules-deploy.xml"), """
                <rules-deploy>
                    <isProvideRuntimeContext>false</isProvideRuntimeContext>
                    %s
                </rules-deploy>
                """.formatted(settings));
    }
}
