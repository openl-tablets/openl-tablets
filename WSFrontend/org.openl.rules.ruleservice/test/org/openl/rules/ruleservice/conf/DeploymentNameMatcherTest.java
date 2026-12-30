package org.openl.rules.ruleservice.conf;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class DeploymentNameMatcherTest {

    @Test
    void shouldMatch_whenSourcePatternIsNull() {
        var matcher = new DeploymentNameMatcher(null);
        assertTrue(matcher.hasMatches("foo"));
        assertTrue(matcher.hasMatches("bar"));
    }

    @Test
    void shouldMatch_whenSourcePatternIsBlank() {
        var matcher = new DeploymentNameMatcher(" ");
        assertTrue(matcher.hasMatches("foo"));
        assertTrue(matcher.hasMatches("bar"));
    }

    @Test
    void shouldMatchByFullName() {
        var matcher = new DeploymentNameMatcher("foo");
        assertTrue(matcher.hasMatches("foo"));
        assertFalse(matcher.hasMatches("foo-bar"));
        assertFalse(matcher.hasMatches("bar"));
    }

    @Test
    void shouldMatchByPrefixPattern() {
        var matcher = new DeploymentNameMatcher("foo*");
        assertTrue(matcher.hasMatches("foo"));
        assertTrue(matcher.hasMatches("foo-bar"));
        assertFalse(matcher.hasMatches("bar"));
    }

    @Test
    void shouldMatchByPostfixPattern() {
        var matcher = new DeploymentNameMatcher("*foo");
        assertTrue(matcher.hasMatches("foo"));
        assertTrue(matcher.hasMatches("bar-foo"));
        assertFalse(matcher.hasMatches("foo-bar"));
        assertFalse(matcher.hasMatches("bar"));
    }

    @Test
    void shouldMatchByPostfixOrPrefixPattern() {
        var matcher = new DeploymentNameMatcher("*foo, bar*");
        assertTrue(matcher.hasMatches("foo"));
        assertTrue(matcher.hasMatches("buz-foo"));
        assertFalse(matcher.hasMatches("foo-bar"));
        assertTrue(matcher.hasMatches("bar"));
    }

    @Test
    void shouldMatchAnyName_whenAnyPatternIsASingleWildcard() {
        for (var source : new String[]{"foo,*", "foo, *", "*,foo", " * "}) {
            var matcher = new DeploymentNameMatcher(source);
            assertTrue(matcher.hasMatches("foo"), source);
            assertTrue(matcher.hasMatches("bar"), source);
        }
    }

    @Test
    void shouldMatchANameWithRegexQuotes() {
        var matcher = new DeploymentNameMatcher("a\\Eb*");
        assertTrue(matcher.hasMatches("a\\Eb-1"));
        assertFalse(matcher.hasMatches("ab-1"));
    }

    @Test
    void shouldMatchByPrefixPattern_NotMatchByPostfixPattern_whenPostfixPatternNotCorrect() {
        var matcher = new DeploymentNameMatcher("**foo, bar*");
        assertFalse(matcher.hasMatches("foo"));
        assertFalse(matcher.hasMatches("buz-foo"));
        assertFalse(matcher.hasMatches("foo-bar"));
        assertTrue(matcher.hasMatches("bar"));
    }


    @Test
    void manyWildcardsDoNotDelayFiltering() {
        var name = "a".repeat(50);
        var suffix = new DeploymentNameMatcher("*a*a*a*a*a*a*a*a*b");
        var middle = new DeploymentNameMatcher("*a*a*a*a*a*a*a*a*b*");
        assertTimeout(Duration.ofSeconds(1), () -> {
            assertFalse(suffix.hasMatches(name));
            assertFalse(middle.hasMatches(name));
            assertTrue(suffix.hasMatches(name + "b"));
            assertTrue(middle.hasMatches(name + "ba"));
        });
    }

    @Test
    void literalPartsMustNotOverlap() {
        var matcher = new DeploymentNameMatcher("ab*bc*cd");
        assertFalse(matcher.hasMatches("abcd"));
        assertFalse(matcher.hasMatches("abbcd"));
        assertTrue(matcher.hasMatches("abbccd"));
        assertTrue(matcher.hasMatches("ab/bc😺cd"));
    }

    @Test
    void onlyStarsAreWildcards() {
        var matcher = new DeploymentNameMatcher(" ,a*?.[b]*, ");
        assertTrue(matcher.hasMatches("a?.[b]"));
        assertFalse(matcher.hasMatches("axb"));
        assertFalse(matcher.hasMatches("a\n?.[b]"));
    }

    @Test
    void noValidPatternAllowsAllDeployments() {
        assertTrue(new DeploymentNameMatcher(" ,foo**,**bar").hasMatches("any"));
    }
}
