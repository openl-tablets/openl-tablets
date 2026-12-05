package org.openl.rules.datatype;


import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;

class WrongAliasDatatypeTest {

    @Test
    void test1() {
        assertNotNull(TestUtils.create("test/rules/datatype/WrongAliasDatatype1Test.xlsx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "test/rules/datatype/WrongAliasDatatype2Test.xlsx",
            "test/rules/datatype/WrongAliasDatatype3Test.xlsx",
            "test/rules/datatype/WrongAliasDatatype4Test.xlsx",
            "test/rules/datatype/WrongAliasDatatypeUsage2Test.xlsx",
            "test/rules/datatype/WrongAliasDatatypeUsage3Test.xlsx",
            "test/rules/datatype/WrongAliasDatatypeUsage4Test.xlsx",
            "test/rules/datatype/WrongAliasDatatypeUsage5Test.xlsx",
            "test/rules/datatype/WrongAliasDatatypeUsage6Test.xlsx"})
    void test2(String value) {
        assertThrows(Exception.class, () -> TestUtils.create(value));
    }
}
