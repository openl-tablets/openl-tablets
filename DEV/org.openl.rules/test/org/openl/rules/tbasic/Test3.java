package org.openl.rules.tbasic;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;

class Test3 {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "test/rules/tbasic0/Algorithm3-0.xls|Insufficient rows. Must be more than 2.",
            "test/rules/tbasic0/Algorithm3-4.xls|Operation must have value in Condition.",
            "test/rules/tbasic0/Algorithm3-4.xls|Operation must have value in Condition.",
            "test/rules/tbasic0/Test_Duplicate_Column_In_TBasic.xls|Duplicate column",
            "test/rules/tbasic0/Algorithm3-7.xls|Invalid column id"})
    void test0(String value, String expected) {
        TestUtils.assertEx(value, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "test/rules/tbasic0/Algorithm3-1.xls",
            "test/rules/tbasic0/Algorithm3-2.xls",
            "test/rules/tbasic0/Algorithm3-3.xls",
            "test/rules/tbasic0/Algorithm3-6.xls",
            "test/rules/tbasic0/Algorithm3-8.xls",
            "test/rules/tbasic0/Algorithm3-9.xls"})
    void test1(String value) {
        TestUtils.create(value, ITestAlgorithm1.class).modification();
    }
}
