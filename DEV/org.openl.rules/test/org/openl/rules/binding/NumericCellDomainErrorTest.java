package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.message.OpenLMessage;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A number in a cell is read and checked once, so a value outside the domain of an alias type is reported once.
 */
class NumericCellDomainErrorTest {

    @TempDir
    Path folder;

    @Test
    void aNumberOutsideTheAliasDomainIsReportedOnce() throws IOException {
        var file = folder.resolve("Levels.xlsx");
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet("Main");
            sheet.createRow(0).createCell(0).setCellValue("Datatype Level <Integer>");
            sheet.createRow(1).createCell(0).setCellValue(1);
            sheet.createRow(2).createCell(0).setCellValue(2);
            sheet.createRow(3).createCell(0).setCellValue(3);
            sheet.createRow(5).createCell(0).setCellValue("SimpleRules Level pick(String key)");
            var header = sheet.createRow(6);
            header.createCell(0).setCellValue("Key");
            header.createCell(1).setCellValue("Level");
            var rule = sheet.createRow(7);
            rule.createCell(0).setCellValue("a");
            rule.createCell(1).setCellValue(4);
            workbook.write(output);
        }

        var compiled = new RulesEngineFactory<>(file.toString()).getCompiledOpenClass();

        var errors = compiled.getAllMessages().stream().filter(OpenLMessage::isError).map(OpenLMessage::getSummary)
                .toList();
        assertEquals(1, errors.size(), errors::toString);
    }
}
