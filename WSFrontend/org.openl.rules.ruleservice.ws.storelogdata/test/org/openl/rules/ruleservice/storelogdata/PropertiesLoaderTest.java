package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;

/**
 * The properties of an application context, as the storages of request logs are configured with.
 */
class PropertiesLoaderTest {

    private final GenericApplicationContext context = new GenericApplicationContext();

    private void addLast(String name, Map<String, Object> properties) {
        context.getEnvironment().getPropertySources().addLast(new MapPropertySource(name, properties));
    }

    @Test
    void readsThePropertiesOfEverySourceWithTheirPlaceholdersResolved() {
        addLast("first", Map.of("db.url", "jdbc:h2:mem:${db.name}", "db.pool", 5));
        addLast("second", Map.of("db.name", "logs"));

        var properties = PropertiesLoader.getApplicationContextProperties(context);

        assertEquals("jdbc:h2:mem:logs", properties.getProperty("db.url"));
        assertEquals("5", properties.getProperty("db.pool"));
        assertEquals("logs", properties.getProperty("db.name"));
    }

    @Test
    void takesTheValueOfTheSourceThatComesFirst() {
        addLast("first", Map.of("db.name", "logs"));
        addLast("second", Map.of("db.name", "other", "db.user", "sa"));

        var properties = PropertiesLoader.getApplicationContextProperties(context);

        assertEquals("logs", properties.getProperty("db.name"));
        assertEquals("sa", properties.getProperty("db.user"));
    }

    @Test
    void leavesOutAPropertyWhosePlaceholderCannotBeResolved() {
        addLast("first", Map.of("db.url", "jdbc:h2:mem:${db.missing}", "db.user", "sa"));

        var properties = PropertiesLoader.getApplicationContextProperties(context);

        assertFalse(properties.containsKey("db.url"));
        assertEquals("sa", properties.getProperty("db.user"));
    }

    @Test
    void leavesOutTheSourcesThatCannotListTheirProperties() {
        context.getEnvironment().getPropertySources().addFirst(new PropertySource<>("opaque") {
            @Override
            public Object getProperty(String name) {
                return "hidden.key".equals(name) ? "hidden" : null;
            }
        });

        var properties = PropertiesLoader.getApplicationContextProperties(context);

        assertFalse(properties.containsKey("hidden.key"));
    }
}
