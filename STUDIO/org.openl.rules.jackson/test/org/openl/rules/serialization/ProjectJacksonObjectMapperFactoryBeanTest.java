package org.openl.rules.serialization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.PropertyNamingStrategy;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import org.openl.rules.project.model.RulesDeploy;

/**
 * @author Yury Molchan
 */
class ProjectJacksonObjectMapperFactoryBeanTest {

    @Test
    void readsTheDefaultTypingModeInAnyCase() throws Exception {
        var objectMapper = withDefaultTypingMode(" non_final_and_enums ").createJacksonObjectMapper();

        assertEquals("[\"java.util.concurrent.TimeUnit\",\"SECONDS\"]",
                objectMapper.writeValueAsString(TimeUnit.SECONDS));
    }

    @Test
    void rejectsAnUnknownDefaultTypingMode() {
        var factory = withDefaultTypingMode("EVERYTHING");

        var e = assertThrows(ObjectMapperConfigurationParsingException.class, factory::createJacksonObjectMapper);
        assertEquals("Expected JAVA_LANG_OBJECT/OBJECT_AND_NON_CONCRETE/NON_CONCRETE_AND_ARRAYS/NON_FINAL"
                        + "/NON_FINAL_AND_ENUMS/DISABLED value for 'jackson.defaultTypingMode' in the configuration"
                        + " for service 'Rules'.",
                e.getMessage());
    }

    @Test
    void rejectsAnUnknownGlobalDefaultTypingModeWithoutRulesDeploy() {
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test",
                Map.of("ruleservice." + ProjectJacksonObjectMapperFactoryBean.JACKSON_DEFAULT_TYPING_MODE, "EVERYTHING")));
        var factory = new ProjectJacksonObjectMapperFactoryBean();
        factory.setEnvironment(environment);

        var e = assertThrows(ObjectMapperConfigurationParsingException.class, factory::createJacksonObjectMapper);
        assertEquals("Expected JAVA_LANG_OBJECT/OBJECT_AND_NON_CONCRETE/NON_CONCRETE_AND_ARRAYS/NON_FINAL"
                        + "/NON_FINAL_AND_ENUMS/DISABLED value for 'jackson.defaultTypingMode' in the configuration.",
                e.getMessage());
    }

    @Test
    void namesAPropertyNamingStrategyClassThatIsNotFound() {
        var e = assertThrows(ObjectMapperConfigurationParsingException.class,
                () -> namingStrategy("org.openl.MissingStrategy"));
        assertEquals("Failed to load property naming strategy class 'org.openl.MissingStrategy' for service 'Rules'.",
                e.getMessage());
    }

    @Test
    void namesAPropertyNamingStrategyClassOfAnotherKind() {
        var e = assertThrows(ObjectMapperConfigurationParsingException.class,
                () -> namingStrategy("java.lang.String"));
        assertEquals("Failed to load property name strategy class 'java.lang.String' for service 'Rules'. The class"
                        + " must be an implementation of interface"
                        + " 'com.fasterxml.jackson.databind.PropertyNamingStrategy'.",
                e.getMessage());
    }

    @Test
    void namesAPropertyNamingStrategyClassThatCannotBeInstantiated() {
        var className = AbstractStrategy.class.getName();
        var e = assertThrows(ObjectMapperConfigurationParsingException.class, () -> namingStrategy(className));
        assertEquals("Failed to instantiate property name strategy class '%s' for service 'Rules'."
                .formatted(className), e.getMessage());
    }

    @Test
    void rejectsAnUnknownJsonTypeInfoId() {
        var rulesDeploy = new RulesDeploy();
        rulesDeploy.setServiceName("Rules");
        rulesDeploy.setConfiguration(Map.of(ProjectJacksonObjectMapperFactoryBean.JACKSON_JSON_TYPE_INFO_ID, "FOO"));
        var factory = new ProjectJacksonObjectMapperFactoryBean();
        factory.setRulesDeploy(rulesDeploy);

        var e = assertThrows(ObjectMapperConfigurationParsingException.class, factory::createJacksonObjectMapper);
        assertEquals("Expected NONE/CLASS/MINIMAL_CLASS/NAME/SIMPLE_NAME/DEDUCTION/CUSTOM value for"
                + " 'jackson.jsonTypeInfoId' in the configuration for service 'Rules'.", e.getMessage());
    }

    private static void namingStrategy(String className) {
        var rulesDeploy = new RulesDeploy();
        rulesDeploy.setServiceName("Rules");
        rulesDeploy.setConfiguration(Map.of(ProjectJacksonObjectMapperFactoryBean.JACKSON_PROPERTY_NAMING_STRATEGY,
                className));
        ProjectJacksonObjectMapperFactoryBean.extractPropertyNamingStrategy(rulesDeploy,
                ProjectJacksonObjectMapperFactoryBeanTest.class.getClassLoader());
    }

    abstract static class AbstractStrategy extends PropertyNamingStrategy {
    }

    private static ProjectJacksonObjectMapperFactoryBean withDefaultTypingMode(String defaultTypingMode) {
        var rulesDeploy = new RulesDeploy();
        rulesDeploy.setServiceName("Rules");
        rulesDeploy.setConfiguration(Map.of(ProjectJacksonObjectMapperFactoryBean.JACKSON_DEFAULT_TYPING_MODE,
                defaultTypingMode));
        var factory = new ProjectJacksonObjectMapperFactoryBean();
        factory.setRulesDeploy(rulesDeploy);
        return factory;
    }
}
