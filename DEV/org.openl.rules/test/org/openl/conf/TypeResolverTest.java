package org.openl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class TypeResolverTest {

    private final List<String> loaded = new ArrayList<>();

    private final TypeResolver resolver = new TypeResolver(new ClassLoader(getClass().getClassLoader()) {
        @Override
        public Class<?> loadClass(String name) throws ClassNotFoundException {
            loaded.add(name);
            return super.loadClass(name);
        }
    });

    @Test
    void aClassIsFoundByItsFullName() {
        assertEquals(JavaOpenClass.getOpenClass(StringBuffer.class), resolver.getType("java.lang.StringBuffer"));
        assertNull(resolver.getType("example.Missing"));
        assertEquals(List.of("example.Missing"), loaded);
    }

    /** No Java class has a space in its name, so the classpath is not searched for one. */
    @Test
    void theNameOfAMergedSpreadsheetResultIsNotLookedUpAsAClass() {
        assertNull(resolver.getType("SpreadsheetResultA & SpreadsheetResultB"));
        assertEquals(List.of(), loaded);
    }
}
