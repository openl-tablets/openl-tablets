package org.openl.rules.convertor;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import org.openl.rules.helpers.DoubleRange;

class String2DoubleRangeConvertorTest {

    @Test
    void testParseNull() {
        var converter = String2DataConvertorFactory.getConvertor(DoubleRange.class);
        assertNull(converter.parse(null, null));
    }

}
