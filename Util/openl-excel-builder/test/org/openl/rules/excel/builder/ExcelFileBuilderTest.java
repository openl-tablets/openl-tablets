package org.openl.rules.excel.builder;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.openl.rules.model.scaffolding.ProjectModel;

/**
 * A workbook that cannot be written fails the generation instead of leaving an empty stream.
 *
 * @author Yury Molchan
 */
class ExcelFileBuilderTest {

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
}
