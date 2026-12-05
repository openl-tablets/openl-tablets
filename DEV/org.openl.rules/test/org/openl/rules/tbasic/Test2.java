package org.openl.rules.tbasic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;

class Test2 {
    @ParameterizedTest
    @ValueSource(strings = {
            "test/rules/tbasic0/Algorithm2-1.xls",
            "test/rules/tbasic0/Algorithm2-2.xls",
            "test/rules/tbasic0/Algorithm2-3.xls",
            "test/rules/tbasic0/Algorithm2-4.xls"})
    void test1(String value) {
        TestUtils.create(value, ITestAlgorithm1.class).modification();
    }

    @Test
    void test5() {
        TestUtils.assertEx("test/rules/tbasic0/Algorithm2-5.xls", "Duplicate column");
    }

    @Test
    void test6() {
        TestUtils.assertEx("test/rules/tbasic0/Algorithm2-6.xls", "Invalid column id");
    }
}
