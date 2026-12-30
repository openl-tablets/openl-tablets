package org.openl.rules.lang.xls.load;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.source.IBinarySourceCodeModule;

/**
 * A workbook is loaded from the bytes of its source, whatever the URI of the source says.
 *
 * @author Yury Molchan
 */
class WorkbookLoadUtilsTest {

    /** A URI that cannot be decoded: its percent sign starts no escape. */
    private static final String BROKEN_URI = "file:/rules/Rating%zz.xlsx";

    @Test
    void aWorkbookIsLoadedWhenItsUriCannotBeDecoded() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var workbook = new XSSFWorkbook()) {
            workbook.createSheet("Rules");
            workbook.write(out);
        }
        var source = mock(IBinarySourceCodeModule.class);
        when(source.getUri()).thenReturn(BROKEN_URI);
        var content = spy(new ByteArrayInputStream(out.toByteArray()));
        when(source.getByteStream()).thenReturn(content);

        try (var loaded = WorkbookLoadUtils.loadWorkbook(source)) {
            assertEquals("Rules", loaded.getSheetAt(0).getSheetName());
        }
        verify(content, atLeastOnce()).close();
    }

    @Test
    void aBrokenFileIsToldByItsName() throws IOException {
        var source = mock(IBinarySourceCodeModule.class);
        when(source.getUri()).thenReturn("file:/rules/Bank%20Rating.xlsx");
        var content = spy(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(source.getByteStream()).thenReturn(content);

        var error = assertThrows(OpenlNotCheckedException.class, () -> WorkbookLoadUtils.loadWorkbook(source));

        assertTrue(error.getMessage().startsWith("Cannot open source file 'Bank Rating.xlsx' or file is corrupted"),
                error.getMessage());
        verify(content, atLeastOnce()).close();
    }

    @Test
    void aBrokenFileWithAUriThatCannotBeDecodedIsToldByItsNameAsWritten() {
        var source = mock(IBinarySourceCodeModule.class);
        when(source.getUri()).thenReturn(BROKEN_URI);
        when(source.getByteStream()).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));

        var error = assertThrows(OpenlNotCheckedException.class, () -> WorkbookLoadUtils.loadWorkbook(source));

        assertTrue(error.getMessage().startsWith("Cannot open source file 'Rating%zz.xlsx' or file is corrupted"),
                error.getMessage());
    }
}
