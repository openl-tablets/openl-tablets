package org.openl.rules.tbasic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;

class Test1 {
    @ParameterizedTest
    @ValueSource(strings = {
            "test/rules/tbasic0/Algorithm1-1.xls",
            "test/rules/tbasic0/Algorithm1-2.xls",
            "test/rules/tbasic0/Algorithm1-3.xls",
            "test/rules/tbasic0/Algorithm1-4.xls",
            "test/rules/tbasic0/Algorithm1-6.xls"})
    void test1(String value) {
        TestUtils.create(value, ITestAlgorithm1.class).modification();
    }

    @Test
    void test5() {
        TestUtils.assertEx("test/rules/tbasic0/Algorithm1-5.xls", "Insufficient rows. Must be more than 2.");
    }
}
