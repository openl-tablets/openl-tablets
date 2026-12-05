package org.openl.rules.datatype;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;

class WrongAliasDefaultValuesTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "test/rules/datatype/WrongAliasDefaultValues1.xls",
            "test/rules/datatype/WrongAliasDefaultValues2.xls",
            "test/rules/datatype/WrongAliasDefaultValues3.xls",
            "test/rules/datatype/WrongAliasDefaultValues4.xls"})
    void test1(String value) {
        assertThrows(Exception.class, () -> TestUtils.create(value));
    }
}
