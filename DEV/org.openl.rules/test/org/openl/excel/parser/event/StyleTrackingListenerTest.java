package org.openl.excel.parser.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.apache.poi.hssf.record.FormatRecord;
import org.junit.jupiter.api.Test;

class StyleTrackingListenerTest {

    private final StyleTrackingListener listener = new StyleTrackingListener(rec -> {
    });

    @Test
    void builtinFormat() {
        assertEquals("0.00", listener.getFormatString(2));
    }

    @Test
    void customFormat() {
        listener.processRecord(new FormatRecord(200, "0.000"));
        assertEquals("0.000", listener.getFormatString(200));
    }

    @Test
    void customFormatOverridesBuiltinOne() {
        listener.processRecord(new FormatRecord(2, "0.0"));
        assertEquals("0.0", listener.getFormatString(2));
    }

    @Test
    void missingCustomFormatHasNoFormat() {
        assertNull(listener.getFormatString(200));
    }

    @Test
    void negativeIndexHasNoFormat() {
        assertNull(listener.getFormatString(-1));
    }
}
