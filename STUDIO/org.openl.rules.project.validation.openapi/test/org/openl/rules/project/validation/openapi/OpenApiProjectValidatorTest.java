package org.openl.rules.project.validation.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.beans.Introspector;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.CompiledOpenClass;
import org.openl.OpenClassUtil;
import org.openl.message.OpenLMessage;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;

final class OpenApiProjectValidatorTest {

    private static final String DIR = "test-resources/functionality/";
    private Locale defaultLocale;
    private TimeZone defaultTimeZone;

    @BeforeEach
    void setupLocale() {
        defaultLocale = Locale.getDefault();
        defaultTimeZone = TimeZone.getDefault();
        Locale.setDefault(Locale.US);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(defaultLocale);
        TimeZone.setDefault(defaultTimeZone);
    }

    @Test
    void testOpenApiValidator() {
        final var rulesInFolderTestRunnerWithOpenApiValidator = new RulesInFolderTestRunnerWithOpenApiValidator(
                false,
                false);
        assertFalse(rulesInFolderTestRunnerWithOpenApiValidator.run(DIR), "Test is failed.");
    }

    @Test
    void letsTheClassLoaderOfAValidatedProjectGo() throws Exception {
        var queue = new ReferenceQueue<ClassLoader>();
        var released = validateAndRelease(queue);
        Reference<?> cleared = null;
        for (var i = 0; i < 100 && cleared == null; i++) {
            System.gc();
            cleared = queue.remove(10);
        }
        assertNull(released.get(), "A validated project keeps its class loader in memory.");
    }

    @Test
    void checksEachProjectByItsOwnSettingsWhenReused() throws Exception {
        var validator = new OpenApiProjectValidator();
        assertFalse(validate(validator, "EPBDS-12711").hasErrors());

        var reused = summaries(validate(validator, "EPBDS-10489"));

        assertEquals(summaries(validate(new OpenApiProjectValidator(), "EPBDS-10489")), reused);
    }

    private static CompiledOpenClass validate(OpenApiProjectValidator validator, String project) throws Exception {
        var engineFactory = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>()
                .setProject(DIR + project)
                .build();
        return validator.validate(engineFactory.getProjectDescriptor(), engineFactory.getRulesInstantiationStrategy());
    }

    private static List<String> summaries(CompiledOpenClass compiled) {
        return compiled.getAllMessages().stream().map(OpenLMessage::getSummary).sorted().toList();
    }

    private static WeakReference<ClassLoader> validateAndRelease(ReferenceQueue<ClassLoader> queue)
            throws Exception {
        var engineFactory = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>()
                .setProject(DIR + "EPBDS-12711")
                .build();
        var compiled = new OpenApiProjectValidator().validate(engineFactory.getProjectDescriptor(),
                engineFactory.getRulesInstantiationStrategy());
        assertFalse(compiled.hasErrors(), compiled.getAllMessages().toString());
        var classLoader = compiled.getClassLoader();
        for (var type : compiled.getTypes()) {
            // the JDK keeps what it found of a bean softly, until memory runs short
            Introspector.flushFromCaches(type.getInstanceClass());
        }
        OpenClassUtil.release(compiled);
        return new WeakReference<>(classLoader, queue);
    }

}
