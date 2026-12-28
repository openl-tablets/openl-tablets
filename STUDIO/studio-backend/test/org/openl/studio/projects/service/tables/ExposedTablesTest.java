package org.openl.studio.projects.service.tables;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.ui.ProjectModel;
import org.openl.types.IOpenClass;

class ExposedTablesTest {

    private static final String SHEET = "Rules";

    @TempDir
    Path project;

    @Test
    void aProjectWithoutAFilterExposesEveryRuleAndDataTable() throws Exception {
        assertEquals(Set.of("Premium", "Quote", "helperFactor", "rates"), exposedTables());
    }

    @Test
    void theFiltersOfTheDescriptorDecideByTheNameAServiceCallsTheTableBy() throws Exception {
        // A service calls a Data table by its getter, so a pattern of method names takes the table by that name
        writeDescriptor("", "<include>Premium</include><include>get*</include>");

        assertEquals(Set.of("Premium", "rates"), exposedTables());
    }

    @Test
    void anExcludedTableIsNotExposed() throws Exception {
        writeDescriptor("", "<exclude>helper*</exclude>");

        assertEquals(Set.of("Premium", "Quote", "rates"), exposedTables());
    }

    @Test
    void aTableIsExposedByTheNameItsIdGivesIt() throws Exception {
        writeDescriptor("", "<include>quoteCA</include>");

        assertEquals(Set.of("Quote"), exposedTables());
    }

    @Test
    void aFilterThatCannotBeReadExposesNothing() throws Exception {
        // a glob where the deprecated filter takes a regular expression
        writeDescriptor("<method-filter><includes><value>*Premium*</value></includes></method-filter>", "");

        assertEquals(Set.of(), exposedTables());
    }

    @Test
    void aRuleWithTheNameOfTheGetterReplacesTheDataTable() throws Exception {
        var model = TableTestProjects.projectModel(project, SHEET, sheet -> {
            writeTables(sheet);
            TableTestProjects.row(sheet, 27, 1, "Method String getRates()");
            TableTestProjects.row(sheet, 28, 1, "return \"Low\";");
        });

        assertEquals(Set.of("Premium", "Quote", "getRates", "helperFactor"),
                exposedTables(model, model.getCompiledOpenClass().getOpenClassWithErrors()));
    }

    @Test
    void dataTablesThatHideEachOtherAreNotExposed() throws Exception {
        var model = TableTestProjects.projectModel(project, SHEET, ExposedTablesTest::writeTables);
        // Data tables of the same name in two files: the class of the project keeps none of them
        var compiled = mock(IOpenClass.class);
        when(compiled.getField("rates", true)).thenThrow(new AmbiguousFieldException("rates", List.of()));

        assertEquals(Set.of("Premium", "Quote", "helperFactor"), exposedTables(model, compiled));
    }

    /** Writes the descriptor of the project with a filter of its module and the filters of its exposed methods. */
    private void writeDescriptor(String moduleFilter, String exposedMethods) throws Exception {
        Files.writeString(project.resolve("rules.xml"), """
                <project>
                    <name>Exposed</name>
                    <modules>
                        <module>
                            <name>Rules</name>
                            <rules-root path="Rules.xlsx"/>
                            %s
                        </module>
                    </modules>
                    <exposed-methods>%s</exposed-methods>
                </project>
                """.formatted(moduleFilter, exposedMethods));
    }

    /** The names of the tables that the project exposes. It never exposes a Test table or a datatype. */
    private Set<String> exposedTables() throws Exception {
        var model = TableTestProjects.projectModel(project, SHEET, ExposedTablesTest::writeTables);
        return exposedTables(model, model.getCompiledOpenClass().getOpenClassWithErrors());
    }

    private Set<String> exposedTables(ProjectModel model, IOpenClass compiled) throws Exception {
        var exposed = ExposedTables.of(ProjectResolver.getInstance().resolve(project), compiled);
        var names = new TreeSet<String>();
        for (var node : model.getAllTableSyntaxNodes()) {
            if (exposed.isExposed(node)) {
                names.add(new TableSyntaxNodeAdapter(node).getName());
            }
        }
        return names;
    }

    private static void writeTables(Sheet sheet) {
        TableTestProjects.row(sheet, 1, 1, "SimpleRules Double Premium(String state)");
        TableTestProjects.row(sheet, 2, 1, "State", "Premium");
        TableTestProjects.row(sheet, 3, 1, "CA", "100");

        TableTestProjects.row(sheet, 5, 1, "SimpleRules Double helperFactor(String state)");
        TableTestProjects.row(sheet, 6, 1, "State", "Factor");
        TableTestProjects.row(sheet, 7, 1, "CA", "1.5");

        TableTestProjects.row(sheet, 9, 1, "Data String rates");
        TableTestProjects.row(sheet, 10, 1, "this");
        TableTestProjects.row(sheet, 11, 1, "Rate");
        TableTestProjects.row(sheet, 12, 1, "Low");

        TableTestProjects.row(sheet, 14, 1, "Test Premium PremiumTest");
        TableTestProjects.row(sheet, 15, 1, "state", "_res_");
        TableTestProjects.row(sheet, 16, 1, "State", "Premium");
        TableTestProjects.row(sheet, 17, 1, "CA", "100");

        TableTestProjects.row(sheet, 19, 1, "Datatype Policy");
        TableTestProjects.row(sheet, 20, 1, "String", "state");

        TableTestProjects.row(sheet, 22, 1, "SimpleRules Double Quote(String state)");
        TableTestProjects.row(sheet, 23, 1, "properties", "id", "quoteCA");
        TableTestProjects.row(sheet, 24, 1, "State", "Quote");
        TableTestProjects.row(sheet, 25, 1, "CA", "100");
    }
}
