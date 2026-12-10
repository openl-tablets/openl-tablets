package org.openl.spring.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The default properties of OpenL, collected from every {@code openl-default.properties} of the classpath.
 */
class DefaultPropertySourceTest {

    @Test
    void readsTheDefaultPropertiesAndMarksThemRead() {
        var source = new DefaultPropertySource();

        assertEquals("${user.home}/.openl", source.getProperty("openl.home"));
        assertEquals("true", source.getProperty(DefaultPropertySource.OPENL_CONFIG_LOADED));
        assertTrue(List.of(source.getPropertyNames()).containsAll(List.of("openl.home",
                DefaultPropertySource.OPENL_CONFIG_LOADED)));
    }

    @Test
    void writesEveryDefaultsFileUnderItsName() throws Exception {
        var out = new ByteArrayOutputStream();

        DefaultPropertySource.transferAllOpenLDefaultProperties(out);

        var text = out.toString(StandardCharsets.UTF_8);
        assertTrue(text.startsWith("#####"), text);
        assertTrue(text.contains("\n### From: openl-default.properties\n"), text);
        assertTrue(text.contains("openl.home = ${user.home}/.openl"), text);
    }
}
