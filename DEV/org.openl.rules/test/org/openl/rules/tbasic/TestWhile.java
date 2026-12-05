package org.openl.rules.tbasic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.TestUtils;

/**
 * Created by dl on 9/9/14.
 */
class TestWhile {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "test/rules/tbasic1/WHILE_F1.xls|Operation must not have value in Action.",
            "test/rules/tbasic1/WHILE_F2.xls|Operation must not have value in Action.",
            "test/rules/tbasic1/WHILE_F3.xls|Operation must have value in Action.",
            "test/rules/tbasic1/WHILE_F4.xls|Operation must have value in Condition.",
            "test/rules/tbasic1/WHILE_F5.xls|Operation must have value in Condition."})
    void test1(String value, String expected) {
        TestUtils.assertEx(value, expected);
    }

    @Test
    void test6() {
        TestUtils.create("test/rules/tbasic1/WHILE_P1.xls", ITestAlgorithm1.class).modification();
    }

    @Test
    void test7() {
        TestUtils.create("test/rules/tbasic1/WHILE_P2.xls", ITestAlgorithm1.class).modification();
    }
}
