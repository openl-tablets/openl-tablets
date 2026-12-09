package org.openl.rules.tbasic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.TestUtils;

/**
 * @author Yury Molchan
 */
class TestOnError {

    @TempDir
    private Path folder;

    @Test
    void theErrorHandlerGetsTheFailureOfTheAlgorithm() throws IOException {
        var rules = workbook(new String[][]{
                {"Algorithm String calc(String text)"},
                {"Label", "Description", "Operation", "Condition", "Action"},
                {"Label", "Description", "Operation", "Condition", "Action"},
                {"", "", "RETURN", "text.substring(5)", ""},
                {"ON ERROR", "", "SUB", "", "ERROR.getClass().getSimpleName()"}});

        var algorithm = TestUtils.create(rules, Calc.class);

        assertEquals("fg", algorithm.calc("abcdefg"));
        assertEquals("StringIndexOutOfBoundsException", algorithm.calc("abc"));
    }

    private String workbook(String[][] rows) throws IOException {
        var file = folder.resolve("OnError.xlsx");
        try (var workbook = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet("Rules");
            for (var r = 0; r < rows.length; r++) {
                var row = sheet.createRow(r);
                for (var c = 0; c < rows[r].length; c++) {
                    row.createCell(c).setCellValue(rows[r][c]);
                }
            }
            workbook.write(out);
        }
        return file.toString();
    }

    public interface Calc {
        String calc(String text);
    }
}
