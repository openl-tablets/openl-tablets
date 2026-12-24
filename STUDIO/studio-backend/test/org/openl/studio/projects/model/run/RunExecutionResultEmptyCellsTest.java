package org.openl.studio.projects.model.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import static org.openl.studio.projects.service.tables.TableTestProjects.merge;
import static org.openl.studio.projects.service.tables.TableTestProjects.projectModel;
import static org.openl.studio.projects.service.tables.TableTestProjects.row;

import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Sheet;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.testmethod.TestDescription;
import org.openl.rules.testmethod.TestSuite;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.ui.ProjectModel;
import org.openl.studio.config.ObjectSchemaGeneratorConfiguration;
import org.openl.studio.projects.model.SpreadsheetResultView;
import org.openl.studio.projects.model.SpreadsheetResultView.CellPosition;
import org.openl.studio.projects.service.ExecutableMethods;
import org.openl.studio.projects.service.tables.TableTestProjects;

/**
 * Validates that the layout of a spreadsheet result tells a cell its author left empty from a formula that returned
 * nothing, for tables run the way the run API runs them.
 */
class RunExecutionResultEmptyCellsTest {

    private static final String NOTHING = "= (String) null";

    private static ProjectModel module;

    @BeforeAll
    static void compileModule(@TempDir Path dir) throws Exception {
        module = projectModel(dir, "Rules", sheet -> {
            table(sheet, 1, "Spreadsheet SpreadsheetResult Untyped()",
                    new String[]{"Step", "Description", "Value"},
                    new String[]{"Premium", null, "= 100"},
                    new String[]{"Surcharge", "Extra charge", NOTHING});
            table(sheet, 7, "Spreadsheet SpreadsheetResult Typed()",
                    new String[]{"Step", "Description : String", "Value : Double", "Count : int"},
                    new String[]{"Premium", null, null, null},
                    new String[]{"Surcharge", NOTHING, "= 1.5", "= 2"});
            table(sheet, 13, "Spreadsheet SpreadsheetResult Outer()",
                    new String[]{"Step", "Description", "Value"},
                    new String[]{"Rate", null, "= 1"},
                    new String[]{"RETURN", null, "= Untyped()"});
            table(sheet, 19, "Method SpreadsheetResult Delegating()",
                    new String[]{"return Untyped();"});
            version(sheet, 25, "CA", null, "first");
            version(sheet, 32, "NY", "second", null);
        });
        assertEquals(List.of(), List.copyOf(module.getOpenedModuleCompiledOpenClass().getAllMessages()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void listsTheEmptyCellAndNotTheFormulaThatReturnedNothing(boolean currentOpenedModule) {
        var spreadsheet = run("Untyped", null, currentOpenedModule);

        assertEquals(List.of(new CellPosition(0, 0)), spreadsheet.emptyCells());
        assertNull(spreadsheet.cells().getFirst().getFirst(), "an empty cell has no value");
        assertNull(spreadsheet.cells().get(1).get(1), "a formula that returned nothing has no value either");
    }

    /** The type of a column says nothing about its cells: a schema describes an empty cell and a formula alike. */
    @Test
    void listsTheEmptyCellsOfTypedColumnsButNotTheDefaultOfAPrimitive() {
        var spreadsheet = run("Typed", null, true);

        assertEquals(List.of(new CellPosition(0, 0), new CellPosition(0, 1)), spreadsheet.emptyCells());
        assertEquals("0", spreadsheet.cells().getFirst().get(2).asText(), "an empty cell of int holds 0");
    }

    /** The empty cells of the executed table are not those of the result it took from another one. */
    @ParameterizedTest
    @ValueSource(strings = {"Outer", "Delegating"})
    void listsNoneForAResultAnotherTableCalculated(String name) {
        var spreadsheet = run(name, null, true);

        assertEquals(List.of("Premium", "Surcharge"), spreadsheet.rows(), "the result is that of Untyped");
        assertEquals(List.of(), spreadsheet.emptyCells());
    }

    /** The versions have the same steps, and the context picks the one whose empty cells count. */
    @Test
    void listsTheEmptyCellsOfTheVersionTheContextPicks() {
        assertEquals(List.of(new CellPosition(0, 0)), run("Versioned", in(UsStatesEnum.CA), true).emptyCells());
        assertEquals(List.of(new CellPosition(1, 0)), run("Versioned", in(UsStatesEnum.NY), true).emptyCells());
    }

    private static SpreadsheetResultView run(String name,
                                             @Nullable IRulesRuntimeContext context,
                                             boolean currentOpenedModule) {
        var table = TableTestProjects.table(module, name);
        var method = ExecutableMethods.resolveMethod(module, table, currentOpenedModule, context);
        if (context != null) {
            assertInstanceOf(OpenMethodDispatcher.class, method, "a context is run through the dispatcher");
        }
        var suite = new TestSuite(new TestDescription(method, context, new Object[0], null));
        var compiled = ExecutableMethods.compiledOpenClass(module, currentOpenedModule);
        var results = suite.invokeSequentially(compiled.getOpenClassWithErrors(), 1);

        var objectMapper = new ObjectMapper();
        var schemaGenerator = new ObjectSchemaGeneratorConfiguration().schemaGenerator(objectMapper);
        var result = new RunExecutionResultMapper(objectMapper, schemaGenerator, null).mapResult(results, true);
        assertEquals(List.of(), result.errors());
        var spreadsheet = result.resultSpreadsheet();
        assertNotNull(spreadsheet, name + " returns a spreadsheet result");
        return spreadsheet;
    }

    private static IRulesRuntimeContext in(UsStatesEnum state) {
        var context = RulesRuntimeContextFactory.buildRulesRuntimeContext();
        context.setUsState(state);
        return context;
    }

    private static void table(Sheet sheet, int top, String header, String[]... lines) {
        row(sheet, top, 1, header);
        if (lines[0].length > 1) {
            merge(sheet, top, top, 1, lines[0].length);
        }
        for (var i = 0; i < lines.length; i++) {
            row(sheet, top + 1 + i, 1, lines[i]);
        }
    }

    private static void version(Sheet sheet, int top, String state, @Nullable String first, @Nullable String second) {
        table(sheet, top, "Spreadsheet SpreadsheetResult Versioned()",
                new String[]{"properties", "state", state},
                new String[]{"Step", "Description", "Value"},
                new String[]{"One", first, "= 1"},
                new String[]{"Two", second, "= 2"});
    }
}
