package org.openl.excel.parser.event;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.FileInputStream;
import java.io.IOException;

import org.junit.jupiter.api.Test;

import org.openl.excel.parser.BaseReaderTest;
import org.openl.excel.parser.ExcelParseException;
import org.openl.excel.parser.ExcelReader;
import org.openl.excel.parser.FolderUtils;

class EventInputStreamReaderTest extends BaseReaderTest {
    @Override
    protected ExcelReader createReader() throws IOException {
        return new EventReader(new FileInputStream(FolderUtils.getResourcesFolder() + "small.xls"));
    }

    @Test
    void tellsAStreamThatCannotBeCopied() {
        var stream = unreadableStream();

        assertThrows(ExcelParseException.class, () -> new EventReader(stream));
    }
}
