package org.openl.rules.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.openl.message.Severity;
import org.openl.rules.lang.xls.TableSyntaxNodeUtils;
import org.openl.rules.project.resolving.ProjectResolver;

class ProjectWithErrorsTest extends AbstractWorkbookGeneratingTest {
    private static final String SHEET_NAME = "Test";
    private static final String MAIN_MODULE_FILE_NAME = "MainModule.xls";
    private ProjectModel pm;
    public boolean singleModuleMode;

    private static Iterable<Object[]> data() {
        return Arrays.asList(new Object[][]{{true}, {false}});
    }

    @BeforeEach
    void init() throws Exception {
        createMainModule();

        WebStudio ws = mock(WebStudio.class);
        when(ws.getProjectResolver()).thenReturn(ProjectResolver.getInstance());

        pm = new ProjectModel(ws);
        pm.setModuleInfo(getModules().getFirst());
    }

    @MethodSource("data")
    @ParameterizedTest(name = "singleModuleMode: {0}")
    void testTypesAndTestMethodsCount(boolean singleModuleMode) {
        initProjectWithErrorsTest(singleModuleMode);
        assertTrue(pm.getCompiledOpenClass().hasErrors());

        assertEquals(1, pm.getAllTestMethods().length);
        assertEquals(1, pm.getCompiledOpenClass().getOpenClassWithErrors().getTypes().size());
    }

    @Test
    void errorsAreFoundForTheTablesThatHaveThem() {
        var nodes = pm.getAllTableSyntaxNodes();
        var withErrors = nodes.stream()
                .filter(node -> !pm.getErrorsByUri(node.getUri()).isEmpty())
                .map(TableSyntaxNodeUtils::getTableName)
                .sorted()
                .toList();

        assertEquals(List.of("Incorrect", "getGreeting", "getGreetingTest"), withErrors);
        assertTrue(pm.getMessagesByTsn(nodes.iterator().next().getUri(), Severity.INFO).isEmpty());
    }

    private void createMainModule() throws IOException {
        var book = new HSSFWorkbook();
        var sheet = book.createSheet(SHEET_NAME);

        // Correct tables
        String[][] expenseDatatypeTable = {{"Datatype Expense"}, {"String", "area"}};

        String[][] greetingMethodTable = {{"Method String getGreeting(String name)"},
                {"Return \"Hi, \" + name;"}};
        String[][] greetingTestTable = {{"Test getGreeting getGreetingTest"},
                {"name", "_res_"},
                {"Name", "Result"},
                {"John", "Hi, John"}};

        // Tables with errors
        String[][] incorrectDatatypeTable = {{"Datatype Incorrect"}, {"NotExistedType", "area"}};
        String[][] incorrectTestTable = {{"Test notExistedMethod getGreetingTest"},
                {"name", "_res_"},
                {"Name", "Result"},
                {"John", "Hi, John"}};

        createTable(sheet, expenseDatatypeTable);
        createTable(sheet, incorrectDatatypeTable);
        createTable(sheet, greetingMethodTable);
        createTable(sheet, greetingTestTable);
        createTable(sheet, incorrectTestTable);
        writeBook(book, MAIN_MODULE_FILE_NAME);
    }

    private void initProjectWithErrorsTest(boolean singleModuleMode) {
        this.singleModuleMode = singleModuleMode;
    }
}
