package org.openl.spring.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@TestPropertySource(properties = {
        "feature.enabled=true",
        "feature.disabled=false",
        "feature.blank=  ",
        "feature.numeric=42",
        "feature.mode=advanced",
        "feature.FALSE=FALSE"
})
@SpringJUnitConfig(EnableConditionTest.Config.class)
class EnableConditionTest {

    @Configuration
    static class Config {

        @Bean
        @ConditionalOnEnable("feature.enabled")
        String simpleEnabled() {
            return "simpleEnabled";
        }

        @Bean
        @ConditionalOnEnable("feature.disabled")
        String simpleDisabled() {
            return "simpleDisabled";
        }

        @Bean
        @ConditionalOnEnable("feature.missing")
        String simpleMissing() {
            return "simpleMissing";
        }

        @Bean
        @ConditionalOnEnable("feature.blank")
        String simpleBlank() {
            return "simpleBlank";
        }

        @Bean
        @ConditionalOnEnable({"feature.enabled", "feature.numeric"})
        String multipleAllMatch() {
            return "multipleAllMatch";
        }

        @Bean
        @ConditionalOnEnable({"feature.enabled", "feature.disabled"})
        String multipleOneFalse() {
            return "multipleOneFalse";
        }

        @Bean
        @ConditionalOnEnable("feature.mode==advanced")
        String equalsMatch() {
            return "equalsMatch";
        }

        @Bean
        @ConditionalOnEnable("feature.mode==basic")
        String equalsMismatch() {
            return "equalsMismatch";
        }

        @Bean
        @ConditionalOnEnable("feature.mode!=basic")
        String notEqualsMatch() {
            return "notEqualsMatch";
        }

        @Bean
        @ConditionalOnEnable("feature.mode!=advanced")
        String notEqualsMismatch() {
            return "notEqualsMismatch";
        }

        @Bean
        @ConditionalOnEnable("feature.missing==value")
        String equalsMissingProp() {
            return "equalsMissingProp";
        }

        @Bean
        @ConditionalOnEnable("feature.missing!=value")
        String notEqualsMissingProp() {
            return "notEqualsMissingProp";
        }

        @Bean
        @ConditionalOnEnable({"feature.enabled", "feature.mode == advanced"})
        String mixedConditionsMatch() {
            return "mixedConditionsMatch";
        }

        @Bean
        @ConditionalOnEnable({"feature.enabled", "feature.mode != advanced"})
        String mixedConditionsMismatch() {
            return "mixedConditionsMismatch";
        }

        @Bean
        @ConditionalOnEnable("feature.numeric")
        String numericValue() {
            return "numericValue";
        }

        @Bean
        @ConditionalOnEnable("feature.FALSE")
        String uppercaseFalse() {
            return "uppercaseFalse";
        }
    }

    @Autowired
    ApplicationContext ctx;

    @ParameterizedTest
    @ValueSource(strings = {
            "simpleEnabled",
            "numericValue",
            "multipleAllMatch",
            "equalsMatch",
            "notEqualsMatch",
            "notEqualsMissingProp",
            "mixedConditionsMatch"})
    void simpleProperty_true_shouldEnable(String value) {
        assertTrue(ctx.containsBean(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "simpleDisabled",
            "simpleMissing",
            "simpleBlank",
            "uppercaseFalse",
            "multipleOneFalse",
            "equalsMismatch",
            "notEqualsMismatch",
            "equalsMissingProp",
            "mixedConditionsMismatch"})
    void simpleProperty_false_shouldDisable(String value) {
        assertFalse(ctx.containsBean(value));
    }
}
