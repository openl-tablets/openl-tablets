package org.openl.rules.excel.builder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.excel.builder.export.DataTableExporter.DATA_SHEET;
import static org.openl.rules.excel.builder.export.DatatypeTableExporter.DATATYPES_SHEET;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.rules.model.scaffolding.DatatypeModel;
import org.openl.rules.model.scaffolding.FieldModel;
import org.openl.rules.model.scaffolding.ProjectModel;
import org.openl.rules.model.scaffolding.data.DataModel;

/**
 * A workbook that cannot be written fails the generation instead of leaving an empty stream. The columns fit their
 * widest text.
 *
 * @author Yury Molchan
 */
class ExcelFileBuilderTest {

    private static final String LONG_TEXT = "aVeryLongTextThatOnlyAnAutoSizedColumnShowsInFull";
    private static final int MIN_WIDTH = 30 * 256;

    private static final OutputStream FAILING_STREAM = new OutputStream() {
        @Override
        public void write(int b) throws IOException {
            throw new IOException("No space left on device");
        }
    };

    @Test
    void dataTypesWriteFailureIsThrown() {
        var projectModel = new ProjectModel("test", false, Set.of(), List.of(), List.of(), List.of());

        assertThrows(IOException.class, () -> ExcelFileBuilder.generateDataTypes(projectModel, FAILING_STREAM));
    }

    @Test
    void algorithmsModuleWriteFailureIsThrown() {
        assertThrows(IOException.class,
                () -> ExcelFileBuilder.generateAlgorithmsModule(List.of(), List.of(), FAILING_STREAM, null));
    }

    @Test
    void columnFitsTheWidestTextOfALongSheet() throws IOException {
        var fields = new ArrayList<FieldModel>();
        fields.add(new FieldModel(LONG_TEXT, "String"));
        IntStream.range(0, 150).forEach(i -> fields.add(new FieldModel("f" + i, "String")));
        var datatype = new DatatypeModel("Long");
        datatype.setFields(fields);
        var projectModel = new ProjectModel("test", false, Set.of(datatype), List.of(), List.of(), List.of());

        var bos = new ByteArrayOutputStream();
        ExcelFileBuilder.generateDataTypes(projectModel, bos);

        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(bos.toByteArray()))) {
            var width = wb.getSheet(DATATYPES_SHEET).getColumnWidth(2);
            assertTrue(width > MIN_WIDTH, "the first rows were flushed before the columns were measured: " + width);
        }
    }

    @Test
    void columnFitsAWiderTableAboveTheLastOne() throws IOException {
        var wide = new DatatypeModel("Wide");
        wide.setFields(List.of(new FieldModel("first", "String", "a"), new FieldModel("second", "String", LONG_TEXT)));
        var narrow = new DatatypeModel("Narrow");
        narrow.setFields(List.of(new FieldModel("only", "String", "b")));

        var bos = new ByteArrayOutputStream();
        ExcelFileBuilder.generateAlgorithmsModule(List.of(),
                List.of(new DataModel("wide", "Wide", null, wide), new DataModel("narrow", "Narrow", null, narrow)),
                bos,
                null);

        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(bos.toByteArray()))) {
            var width = wb.getSheet(DATA_SHEET).getColumnWidth(2);
            assertTrue(width > MIN_WIDTH, "a column beyond the last table keeps its default width: " + width);
        }
    }
}
