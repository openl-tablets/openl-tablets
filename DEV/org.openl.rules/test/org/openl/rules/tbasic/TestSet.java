package org.openl.rules.tbasic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.TestUtils;

class TestSet {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "test/rules/tbasic1/SET_F1.xls|Operation must not have value in Condition.",
            "test/rules/tbasic1/SET_F2.xls|Operation must not have value in Condition.",
            "test/rules/tbasic1/SET_F3.xls|Operation must have value in Action.",
            "test/rules/tbasic1/SET_F4.xls|Operation SET cannot be multiline."})
    void test1(String value, String expected) {
        TestUtils.assertEx(value, expected);
    }

    @Test
    void test5() {
        TestUtils.create("test/rules/tbasic1/SET_P1.xls", ITestAlgorithm1.class).modification();
    }
}
