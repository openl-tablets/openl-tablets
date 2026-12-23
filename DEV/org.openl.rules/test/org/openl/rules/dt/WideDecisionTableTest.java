package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.CompiledOpenClass;
import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.lang.xls.binding.XlsMetaInfo;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Covers the direction a Smart rules table of 100 and more columns is read in.
 *
 * @author Yury Molchan
 */
class WideDecisionTableTest {

    private static final int RULES = 20;

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(ints = {98, 99, 100, 130})
    void readsAWideTableAsItIsWritten(int conditions) throws Exception {
        var compiled = compile(conditions, written(conditions));

        assertEquals(List.of(), errors(compiled));
        assertFalse(table(compiled).getDtInfo().isTransposed(), "The titles stand in the first row");
        assertEquals(7.0, rate(compiled, conditions, 7));
        assertTrue(namesMoreParametersInFirstRow(compiled), "The titles tell the direction before the table is read");
    }

    @Test
    void readsAWideTableAsItIsWrittenWhenItsTitlesHoldAPartOfTheFieldNames() throws Exception {
        var compiled = compile(130, edit(written(130), rows -> {
            rows[0] = Arrays.stream(rows[0]).map(title -> title.replace("Field ", "")).toArray(String[]::new);
            return rows;
        }));

        assertEquals(List.of(), errors(compiled));
        assertFalse(table(compiled).getDtInfo().isTransposed(), "The titles stand in the first row");
        assertEquals(7.0, rate(compiled, 130, 7));
    }

    @Test
    void takesAWideTableWhoseTitlesNameNoFieldForATransposedOne() throws Exception {
        // Nothing but the width tells the direction, and a table that wide is not read as it is written as well.
        var compiled = compile(130, edit(written(130), rows -> {
            rows[0] = Arrays.stream(rows[0]).map(title -> title.replace("Field Number", "Band")).toArray(String[]::new);
            return rows;
        }));

        assertFalse(namesMoreParametersInFirstRow(compiled), "The titles do not tell the direction");
        assertTrue(table(compiled).getDtInfo().isTransposed(), "The table is shown transposed");
        assertEquals("Smart table has unmatched title 'V0-0'.", errors(compiled).getFirst());
    }

    @ParameterizedTest
    @ValueSource(ints = {98, 99, 100, 130})
    void readsATransposedTableOfManyRulesAsTransposed(int rules) throws Exception {
        // 5 conditions down the first column, each rule in a column of its own.
        var compiled = compile(5, transpose(rows(5, rules)));

        assertEquals(List.of(), errors(compiled));
        assertTrue(table(compiled).getDtInfo().isTransposed(), "The titles stand in the first column");
        assertEquals(7.0, rate(compiled, 5, 7));
        assertFalse(namesMoreParametersInFirstRow(compiled), "The titles stand in the first column");
    }

    @Test
    void reportsTheWrongTitleOfAWideTable() throws Exception {
        var compiled = compile(130, edit(written(130), rows -> {
            rows[0][5] = "Premium Band";
            return rows;
        }));

        assertEquals(List.of("Smart table has unmatched title 'Premium Band'."), errors(compiled));
        assertFalse(table(compiled).getDtInfo().isTransposed(), "The table is shown as it is written");
    }

    @Test
    void reportsTheWrongValueOfAWideTable() throws Exception {
        var compiled = compile(130, edit(written(130), rows -> {
            rows[3][130] = "high";
            return rows;
        }));

        var errors = errors(compiled);
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().contains("'high'"), errors::toString);
        assertFalse(table(compiled).getDtInfo().isTransposed(), "The table is shown as it is written");
    }

    @Test
    void reportsTheWrongTitleOfAWideTransposedTable() throws Exception {
        var compiled = compile(5, transpose(edit(rows(5, 130), rows -> {
            rows[0][2] = "Premium Band";
            return rows;
        })));

        assertEquals(List.of("Smart table has unmatched title 'Premium Band'."), errors(compiled));
        assertTrue(table(compiled).getDtInfo().isTransposed(), "The table is shown transposed");
    }

    @Test
    void reportsTheWrongValueOfAWideTransposedTable() throws Exception {
        var compiled = compile(5, transpose(edit(rows(5, 130), rows -> {
            rows[3][5] = "high";
            return rows;
        })));

        var errors = errors(compiled);
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().contains("'high'"), errors::toString);
        assertTrue(table(compiled).getDtInfo().isTransposed(), "The table is shown transposed");
    }

    /** The rows of a table of the given number of condition columns and 20 rules, titles first. */
    private static String[][] written(int conditions) {
        return rows(conditions, RULES);
    }

    /** A row of titles, then a row per rule: a value per condition and the rate, the number of the rule. */
    private static String[][] rows(int conditions, int rules) {
        var titles = Stream.concat(IntStream.range(0, conditions).mapToObj(i -> "Field Number %d Code".formatted(i)),
                Stream.of("Rate")).toArray(String[]::new);
        return Stream.concat(Stream.<String[]>of(titles),
                IntStream.range(0, rules)
                        .mapToObj(rule -> Stream.concat(IntStream.range(0, conditions).mapToObj(i -> value(i, rule)),
                                Stream.of(String.valueOf(rule))).toArray(String[]::new)))
                .toArray(String[][]::new);
    }

    private static String value(int condition, int rule) {
        return "V%d-%d".formatted(condition, rule);
    }

    private static String[][] edit(String[][] rows, UnaryOperator<String[][]> change) {
        return change.apply(rows);
    }

    private static String[][] transpose(String[][] rows) {
        return IntStream.range(0, rows[0].length)
                .mapToObj(column -> Arrays.stream(rows).map(row -> row[column]).toArray(String[]::new))
                .toArray(String[][]::new);
    }

    /**
     * Compiles a workbook of the Smart rules table {@code rate} holding the given rows and of its datatype.
     *
     * @param fields the number of the text fields of the datatype {@code Policy}
     */
    private CompiledOpenClass compile(int fields, String[][] body) throws IOException {
        var file = dir.resolve("Rules.xlsx");
        try (var workbook = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            var rules = workbook.createSheet("Rules");
            write(rules, 0, new String[]{"SmartRules Double rate(Policy policy)"});
            rules.addMergedRegion(new CellRangeAddress(0, 0, 0, body[0].length - 1));
            for (var row = 0; row < body.length; row++) {
                write(rules, row + 1, body[row]);
            }
            var types = workbook.createSheet("Types");
            write(types, 0, new String[]{"Datatype Policy"});
            types.addMergedRegion(new CellRangeAddress(0, 0, 0, 1));
            for (var field = 0; field < fields; field++) {
                write(types, field + 1, new String[]{"String", field(field)});
            }
            workbook.write(out);
        }
        return new RulesEngineFactory<>(file.toUri().toURL()).getCompiledOpenClass();
    }

    private static void write(Sheet sheet, int index, String[] values) {
        var row = sheet.createRow(index);
        for (var column = 0; column < values.length; column++) {
            row.createCell(column).setCellValue(values[column]);
        }
    }

    private static String field(int index) {
        return "fieldNumber%dCode".formatted(index);
    }

    private static List<String> errors(CompiledOpenClass compiled) {
        return compiled.getAllMessages()
                .stream()
                .filter(message -> message.getSeverity() == Severity.ERROR)
                .map(OpenLMessage::getSummary)
                .toList();
    }

    private static DecisionTable table(CompiledOpenClass compiled) {
        var nodes = ((XlsMetaInfo) compiled.getOpenClassWithErrors().getMetaInfo()).getXlsModuleNode()
                .getXlsTableSyntaxNodes();
        return Arrays.stream(nodes)
                .map(node -> node.getMember())
                .filter(DecisionTable.class::isInstance)
                .map(DecisionTable.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static boolean namesMoreParametersInFirstRow(CompiledOpenClass compiled) {
        var table = table(compiled);
        return DecisionTableHelper.hasMoreParameterTitlesInFirstRow(table, table.getSyntaxNode().getTableBody());
    }

    /** The rate of a policy whose fields hold the values of the given rule. */
    private static Object rate(CompiledOpenClass compiled, int fields, int rule) {
        var module = compiled.getOpenClass();
        var env = new SimpleRuntimeEnv();
        var type = module.findType("Policy");
        var policy = type.newInstance(env);
        for (var field = 0; field < fields; field++) {
            type.getField(field(field)).set(policy, value(field, rule), env);
        }
        return table(compiled).invoke(module.newInstance(env), new Object[]{policy}, env);
    }
}
