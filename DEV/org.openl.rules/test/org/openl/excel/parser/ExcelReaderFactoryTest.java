package org.openl.excel.parser;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.excel.parser.dom.DOMReader;

class ExcelReaderFactoryTest {
    private static final String FOLDER = FolderUtils.getResourcesFolder();

    @Test
    void compareSmallXlsx() {
        compareDifferentImplementations(FOLDER + "small.xlsx");
    }

    @Test
    void compareSmallXls() {
        compareDifferentImplementations(FOLDER + "small.xls");
    }

    @Test
    void namesTheFileOfAnUnknownFormat(@TempDir Path folder) throws IOException {
        var file = Files.writeString(folder.resolve("Bad.xlsx"), "not a workbook");
        var factory = ExcelReaderFactory.sequentialFactory();

        var error = assertThrows(ExcelParseException.class, () -> factory.create(file.toString()));

        assertEquals("Unknown file format of 'Bad.xlsx'", error.getMessage());
    }

    @Test
    void namesTheSourceOfAStreamOfAnUnknownFormat() {
        var stream = new ByteArrayInputStream("not a workbook".getBytes(StandardCharsets.UTF_8));
        var factory = ExcelReaderFactory.sequentialFactory();

        var error = assertThrows(ExcelParseException.class,
                () -> factory.create(stream, "jar:file:/p.zip!/rules/Bad.xls"));

        assertEquals("Unknown file format of 'Bad.xls'", error.getMessage());
    }

    private void compareDifferentImplementations(String fileName) {
        ExcelReaderFactory sequentialFactory = ExcelReaderFactory.sequentialFactory();

        try (var lightReader = sequentialFactory.create(fileName);
             var fullReader = new DOMReader(fileName)) {
            List<? extends SheetDescriptor> fullReaderSheets = fullReader.getSheets();
            List<? extends SheetDescriptor> lightReaderSheets = lightReader.getSheets();

            assertEquals(fullReaderSheets.size(), lightReaderSheets.size());

            for (var i = 0; i < fullReaderSheets.size(); i++) {
                var fullSheet = fullReaderSheets.get(i);
                var lightSheet = lightReaderSheets.get(i);

                assertEquals(fullSheet.getName(), lightSheet.getName());
                assertArrayEquals(fullReader.getCells(fullSheet),
                        lightReader.getCells(lightSheet),
                        "Cells are not equal for sheet '" + fullSheet.getName() + "'");
            }
        }
    }
}
