package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.DefaultLocale;

import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class CaseInsensitiveFieldLocaleTest {

    @Test
    @DefaultLocale("tr-TR")
    void findsTheFieldWhateverTheLocaleOfTheMachine() {
        // The Turkish locale lowers "I" to the dotless letter, which matches no field
        var type = JavaOpenClass.getOpenClass(Policy.class);

        assertNotNull(type.getField("ID", false));
        assertNotNull(type.getField("Limit", false));
    }

    public static class Policy {
        public String id;
        public int limit;
    }
}
