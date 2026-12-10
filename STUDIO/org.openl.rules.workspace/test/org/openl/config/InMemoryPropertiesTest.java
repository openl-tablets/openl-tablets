package org.openl.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertyResolver;
import org.springframework.core.env.StandardEnvironment;

import org.openl.spring.env.RefPropertySource;

class InMemoryPropertiesTest {

    private final InMemoryProperties properties = properties(Map.of(
            "user.mode", "multi",
            "repository.design.uri", "https://git.example.com/rules.git",
            "repository.design.$ref", "repo-git",
            "repo-git.comment-template", "Saved by {username}"));

    @Test
    void readsTheSettingsOfTheEnvironment() {
        assertEquals("multi", properties.getProperty("user.mode"));
        assertEquals("Saved by {username}", properties.getProperty("repository.design.comment-template"));
        assertEquals(Map.of(), properties.getConfig());
    }

    @Test
    void keepsAChangedSettingInMemory() {
        properties.setProperty("user.mode", "single");
        properties.setProperty("max-sessions", 5);

        assertEquals("single", properties.getProperty("user.mode"));
        assertEquals("5", properties.getProperty("max-sessions"));
        assertEquals(Map.of("user.mode", "single", "max-sessions", "5"), properties.getConfig());
    }

    @Test
    void ignoresASettingSetToTheValueItHasAndASettingWithoutAName() {
        properties.setProperty("user.mode", "multi");
        properties.setProperty(null, "value");

        assertEquals(Map.of(), properties.getConfig());
    }

    @Test
    void resolvesAReferenceThroughAChangedSetting() {
        properties.setProperty("repo-git.comment-template", "Changed by {username}");

        assertEquals("Changed by {username}", properties.getProperty("repository.design.comment-template"));
    }

    @Test
    void revertsAChangedSettingToTheValueOfTheEnvironment() {
        properties.setProperty("user.mode", "single");

        properties.revertProperties("user.mode");

        assertEquals("multi", properties.getProperty("user.mode"));
        assertEquals(nulls("user.mode"), properties.getConfig());
    }

    @Test
    void revertsASettingSetToNothing() {
        properties.setProperty("repository.design.uri", null);

        assertEquals(nulls("repository.design.uri"), properties.getConfig());
    }

    @Test
    void keepsTheValueSetAfterARevert() {
        properties.revertProperties("user.mode", "repository.design.uri");

        properties.setProperty("user.mode", "single");
        properties.setProperty("repository.design.uri", "https://git.example.com/rules.git");

        assertEquals(Map.of("user.mode", "single", "repository.design.uri", "https://git.example.com/rules.git"),
                properties.getConfig());
    }

    @Test
    void needsAnEnvironmentOfPropertySources() {
        var resolver = mock(PropertyResolver.class);

        assertThrows(IllegalArgumentException.class, () -> new InMemoryProperties(resolver));
    }

    private static Map<String, String> nulls(String... keys) {
        var map = new HashMap<String, String>();
        for (var key : keys) {
            map.put(key, null);
        }
        return map;
    }

    private static InMemoryProperties properties(Map<String, Object> stored) {
        var environment = new StandardEnvironment();
        var sources = environment.getPropertySources();
        sources.addLast(new MapPropertySource("settings", stored));
        sources.addLast(new RefPropertySource(environment, sources));
        return new InMemoryProperties(environment);
    }
}
