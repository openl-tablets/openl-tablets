package org.openl.rules.ruleservice.publish.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.annotations.Name;

class MethodUtilsTest {

    interface Service {
        void sameNames(@Name("x") int a, @Name("x") int b, @Name("x") int c);

        void keyword(@Name("class") int a, int b);
    }

    @Test
    void givesEachParameterItsOwnName() throws Exception {
        var method = Service.class.getMethod("sameNames", int.class, int.class, int.class);

        assertArrayEquals(new String[]{"x", "arg0", "arg1"}, MethodUtils.getParameterNames(null, method, false));
    }

    @Test
    void keepsTheGeneratedNameForAKeywordName() throws Exception {
        var method = Service.class.getMethod("keyword", int.class, int.class);

        assertArrayEquals(new String[]{"arg0", "arg1"}, MethodUtils.getParameterNames(null, method, false));
    }
}
