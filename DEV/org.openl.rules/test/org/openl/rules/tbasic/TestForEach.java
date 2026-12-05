package org.openl.rules.tbasic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.TestUtils;

/**
 * Created by dl on 9/10/14.
 */
class TestForEach {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "test/rules/tbasic1/FOR_EACH_F1.xls|Compilation failure. The cell should be of the array type",
            "test/rules/tbasic1/FOR_EACH_F5.xls|Compilation failure. The cell should be of the array type",
            "test/rules/tbasic1/FOR_EACH_F6.xls|Compilation failure. The cell should be of the array type"})
    void test1(String value, String expected) {
        TestUtils.assertEx(value, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "test/rules/tbasic1/FOR_EACH_F2.xls|Operation must have value in Condition.",
            "test/rules/tbasic1/FOR_EACH_F3.xls|Operation FOR EACH cannot be singleline.",
            "test/rules/tbasic1/FOR_EACH_F4.xls|Operation must have value in Action.",
            "test/rules/tbasic1/FOR_EACH_F7.xls|Variable 'el' is already defined."})
    void test2(String value, String expected) {
        TestUtils.assertEx(value, expected);
    }

    @Test
    void test8() {
        TestAlgorithm a = TestUtils.create("test/rules/tbasic1/FOR_EACH_P1.xls", TestAlgorithm.class);

        var result = a.calc();
        assertEquals(0, result.intValue());
    }

    @Test
    void test8_1() {
        TestUtils.create("test/rules/tbasic1/FOR_EACH_P2.xls", ITestAlgorithm1.class).modification();
    }

    @Test
    void test9() {
        TestAlgorithm a = TestUtils.create("test/rules/tbasic1/FOR_EACH_P3.xls", TestAlgorithm.class);

        var result = a.calc();
        assertEquals(36, result.intValue());
    }

    @Test
    void test10() {
        TestAlgorithm a = TestUtils.create("test/rules/tbasic1/FOR_EACH_P4.xls", TestAlgorithm.class);

        var result = a.calc();
        assertEquals(114, result.intValue());
    }

    @Test
    void test11() {
        TestAlgorithm a = TestUtils.create("test/rules/tbasic1/FOR_EACH_P5.xls", TestAlgorithm.class);

        var result = a.calc();
        assertEquals(3, result.intValue());
    }

    public interface TestAlgorithm {
        Integer calc();
    }
}
