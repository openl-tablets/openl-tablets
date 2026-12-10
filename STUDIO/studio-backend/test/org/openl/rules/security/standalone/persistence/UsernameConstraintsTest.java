package org.openl.rules.security.standalone.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.stream.Collectors;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UsernameConstraintsTest {

    private static final String CONSECUTIVE_DOTS = "{openl.constraints.username.1.message}";
    private static final String EDGE_DOT = "{openl.constraints.username.2.message}";
    private static final String FORBIDDEN_CHARACTER = "{openl.constraints.username.3.message}";

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"j", "john", "john.smith", "j.r.r.tolkien", "john_smith-2", "john@example.com", "Jörg",
            "DOMAIN.user", "a.b"})
    void acceptsAName(String name) {
        assertEquals(Set.of(), violations(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {".john", "john.", ".", ".j."})
    void refusesANameThatStartsOrEndsWithADot(String name) {
        assertEquals(Set.of(EDGE_DOT), violations(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"john..smith", "a...b"})
    void refusesConsecutiveDots(String name) {
        assertEquals(Set.of(CONSECUTIVE_DOTS), violations(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"john smith", "john\tsmith", "domain\\john", "a/b", "a:b", "a*b", "a?b", "a\"b", "a<b",
            "a>b", "a|b", "a{b", "a}b", "a~b", "a^b", "a%b", "a;b"})
    void refusesSpacesAndTheCharactersOfPathsAndPatterns(String name) {
        assertEquals(Set.of(FORBIDDEN_CHARACTER), violations(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {" john", "john "})
    void refusesSpacesAroundAName(String name) {
        assertEquals(Set.of(FORBIDDEN_CHARACTER), violations(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\nb", "a\u2028b", "a\u2029b"})
    void refusesALineBreak(String name) {
        assertEquals(Set.of(FORBIDDEN_CHARACTER, EDGE_DOT), violations(name));
    }

    @Test
    void refusesAnEmptyName() {
        assertEquals(Set.of(EDGE_DOT, CONSECUTIVE_DOTS), violations(""));
    }

    private static Set<String> violations(String name) {
        return validator.validate(new User(name))
                .stream()
                .map(ConstraintViolation::getMessageTemplate)
                .collect(Collectors.toSet());
    }

    private record User(@UsernameConstraints String name) {
    }
}
