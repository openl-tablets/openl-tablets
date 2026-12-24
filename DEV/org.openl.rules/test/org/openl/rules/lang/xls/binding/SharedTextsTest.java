package org.openl.rules.lang.xls.binding;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;

/**
 * The names and the values that the tables of a module repeat are kept once.
 *
 * @author Yury Molchan
 */
class SharedTextsTest {

    private static IOpenClass module;

    @BeforeAll
    static void compile(@TempDir Path project) throws IOException {
        for (var name : new String[]{"first", "second"}) {
            Files.writeString(project.resolve(name + "Rate.md"), """
                    ---
                    table: Rules Double %sRate(String plan)
                    ---

                    | c1           | ret1       |
                    |--------------|------------|
                    | plan == code | rate       |
                    | String code  | Double rate |
                    | Plan         | Rate       |
                    | Gold         | 1.5        |
                    | Silver       | 1.2        |
                    """.formatted(name));
            Files.writeString(project.resolve(name + "Quote.md"), """
                    ---
                    table: Spreadsheet SpreadsheetResult %sQuote(Double base)
                    ---

                    | Step          | Value                |
                    |---------------|----------------------|
                    | Base          | `= base`             |
                    | Total Premium | `= $Base * 2`        |
                    """.formatted(name));
        }
        Files.writeString(project.resolve("objects.md"), """
                ---
                table: Rules Double objectsRate(String plan)
                ---

                | c1                    | ret1        |
                |-----------------------|-------------|
                | contains(codes, plan) | rate        |
                | Object[] codes        | Double rate |
                | Plans                 | Rate        |
                | Silver, Silver        | 1.2         |
                """);
        var compiled = new RulesEngineFactory<>(project.toString()).getCompiledOpenClass();
        assertEquals("[]", compiled.getAllMessages().toString());
        module = compiled.getOpenClass();
    }

    private static <T extends IOpenMethod> T table(String name, Class<T> type) {
        return module.getMethods().stream()
                .filter(method -> method.getName().equals(name))
                .map(type::cast)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void theHeadersOfTheColumnsOfDecisionTables() {
        var first = table("firstRate", DecisionTable.class).getConditionRows()[0].getName();
        var second = table("secondRate", DecisionTable.class).getConditionRows()[0].getName();

        assertEquals("C1", first);
        assertSame(first, second);
    }

    @Test
    void theValuesOfTheConditionsOfDecisionTables() {
        var first = table("firstRate", DecisionTable.class).getConditionRows()[0].getParamValue(0, 1);
        var second = table("secondRate", DecisionTable.class).getConditionRows()[0].getParamValue(0, 1);

        assertEquals("Silver", first);
        assertSame(first, second);
    }

    @Test
    void theTextsOfAnArrayOfObjects() {
        var codes = (Object[]) table("objectsRate", DecisionTable.class).getConditionRows()[0].getParamValue(0, 0);

        assertArrayEquals(new Object[]{"Silver", "Silver"}, codes);
        assertSame(codes[0], codes[1]);
    }

    @Test
    void theNamesOfTheStepsInTheResultModel() {
        var first = table("firstQuote", Spreadsheet.class).getRowNamesForResultModel();
        var second = table("secondQuote", Spreadsheet.class).getRowNamesForResultModel();

        assertArrayEquals(new String[]{"Base", "Total_Premium"}, first);
        assertSame(first[0], second[0]);
        assertSame(first[1], second[1]);
    }

    @Test
    void theNameOfACellAndOfItsFormula() {
        var formula = SpreadsheetStructureBuilder.getSpreadsheetCellFieldName("Value", "Total Premium");
        var cell = table("firstQuote", Spreadsheet.class).getFieldsCoordinates()
                .keySet()
                .stream()
                .filter("$Value$Total Premium"::equals)
                .findFirst()
                .orElseThrow();

        assertSame(cell, formula);
    }
}
