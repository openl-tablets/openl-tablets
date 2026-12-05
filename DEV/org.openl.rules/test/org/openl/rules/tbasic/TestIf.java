package org.openl.rules.tbasic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.TestUtils;

class TestIf {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "test/rules/tbasic1/IF_F1.xls|Operation must not have value in Action.",
            "test/rules/tbasic1/IF_F2.xls|Operation must have value in Action.",
            "test/rules/tbasic1/IF_F3.xls|Operation must have value in Condition.",
            "test/rules/tbasic1/IF_F4.xls|Operation must have value in Condition.",
            "test/rules/tbasic1/IF_F5.xls|Operation must have value in Condition."})
    void test1(String value, String expected) {
        TestUtils.assertEx(value, expected);
    }

    @Test
    void test6() {
        TestUtils.create("test/rules/tbasic1/IF_P1.xls", ITestAlgorithm1.class).modification();
    }

    @Test
    void test7() {
        TestUtils.create("test/rules/tbasic1/IF_P2.xls", ITestAlgorithm1.class).modification();
    }
}
