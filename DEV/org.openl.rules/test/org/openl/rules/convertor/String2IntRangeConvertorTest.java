package org.openl.rules.convertor;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import org.openl.rules.helpers.IntRange;

class String2IntRangeConvertorTest {

    @Test
    void testParseNull() {
        var converter = String2DataConvertorFactory.getConvertor(IntRange.class);
        assertNull(converter.parse(null, null));
    }

}
