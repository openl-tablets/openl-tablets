package org.openl.rules.datatype;


import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void unknownTypeIsMarkedInTheHeader() {
        var messages = TestUtils
                .collectErrorMessagesFromFileProcessing("test/rules/datatype/WrongAliasDatatype5Test.xlsx");
        assertEquals(1, messages.length);
        assertEquals("Type 'NoType' is not found.", messages[0].getSummary());
        var location = messages[0].getSourceLocation();
        assertEquals("?sheet=Main&cell=A1&start=16&end=23", location.substring(location.indexOf('?')));
    }
}
