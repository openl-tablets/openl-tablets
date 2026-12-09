package org.openl.studio.projects.service.tables;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.tableeditor.model.TableEditorModel;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.model.tables.CopyTableRequest;
import org.openl.studio.projects.model.tables.RawTableCell;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.model.tables.TableProperty;
import org.openl.studio.projects.service.tables.read.RawTableRead;
import org.openl.studio.projects.service.tables.read.RawTableReader;
import org.openl.studio.projects.service.tables.write.TableWriter;

/**
 * Verifies that a copy is a faithful duplicate. The fixture holds {@code BankLimitIndex}, a formatted decision table
 * with a merged header and a {@code String[]} column, so the copy exercises styles, merges and a typed column at once.
 */
class TableCopyServiceTest {

    private static final PropertyDefinitions BUILT_IN = PropertyDefinitions.builtIn();

    private static final Path FIXTURE = Path
            .of("test-resources/org/openl/studio/projects/service/tables/copy/BankLimits.xlsx");

    private final SystemPropertiesService systemPropertiesService = mock(SystemPropertiesService.class);
    private final TableCopyService service =
            new TableCopyServiceImpl(systemPropertiesService, new TableVersionService(), mock(TableFormatting.class));
    private final TableCreatorService creator = new TableCreatorService(null, null, null, null, null,
            mock(TableFormatting.class), null);
    private final RawTableReader reader = new RawTableReader();

    @Test
    void copyKeepsTheBodyValuesStylesAndMerges(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        // Read the source with styles before writing the copy, so the copy is compared against the original.
        var sourceView = reader.read(source.table(), RawTableRead.builder().withStyles(true).build());

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        var copyId = service.copyInto(source.table(), "BankLimitIndexCopy", null, destGrid, tables(source), null);

        var copy = resolve(projectDir, "BankLimitIndexCopy").table();
        assertEquals(copy.getId(), copyId, "the copy is known by the id its compile gives it");
        var copyView = reader.read(copy, RawTableRead.builder()
                .withStyles(true)
                .build());

        // The header is renamed after the copy but keeps the source header's style.
        assertTrue(String.valueOf(cell(copyView, 0, 0).value()).contains("BankLimitIndexCopy"),
                "the header is renamed after the copy");
        assertEquals(cell(sourceView, 0, 0).style(), cell(copyView, 0, 0).style(), "the header keeps its style");

        // Everything below the header — properties (kept) and body — is copied verbatim: values, styles and merges.
        assertEquals(sourceView.source.size(), copyView.source.size(), "the copy has the source's rows");
        for (var row = 1; row < sourceView.source.size(); row++) {
            var sourceRow = sourceView.source.get(row);
            var copyRow = copyView.source.get(row);
            assertEquals(sourceRow.size(), copyRow.size(), "row " + row + " has the source's width");
            for (var column = 0; column < sourceRow.size(); column++) {
                assertSameCell(sourceRow.get(column), copyRow.get(column), row, column);
            }
        }
    }

    /** A header merged over two rows is copied as a header of one row, so no row of it is taken for the body. */
    @Test
    void copyWritesAHeaderMergedOverRowsOnce(@TempDir Path projectDir) throws Exception {
        Files.copy(FIXTURE.resolveSibling("TwoRowHeader.xlsx"), projectDir.resolve("TwoRowHeader.xlsx"));
        var source = resolve(projectDir, "Somelogic");
        var sourceView = reader.read(source.table(), RawTableRead.builder().build());

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "SomelogicCopy", null, destGrid, tables(source), null);

        var copyView = reader.read(resolve(projectDir, "SomelogicCopy").table(), RawTableRead.builder().build());
        assertEquals("Spreadsheet SpreadsheetResult SomelogicCopy()", cell(copyView, 0, 0).value());
        assertEquals(sourceView.source.size() - 1, copyView.source.size(), "the header takes one row");
        assertEquals(List.of("Step", "Value", "Note"), copyView.source.get(1).stream().map(RawTableCell::value).toList(),
                "the body follows the header");
    }

    @Test
    void copyWritesTheRequestedPropertiesInPlaceOfTheSource(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "BankLimitIndexCopy",
                List.of(new TableProperty("state", "AL"), new TableProperty("lob", " ")), destGrid, tables(source),
                null);

        var copyView = reader.read(resolve(projectDir, "BankLimitIndexCopy").table(), RawTableRead.builder()
                .withStyles(true)
                .build());
        var values = copyView.source.stream()
                .flatMap(List::stream)
                .map(RawTableCell::value)
                .filter(Objects::nonNull)
                .map(Object::toString)
                .toList();
        assertTrue(values.contains("properties"), "a properties section is written");
        assertTrue(values.contains("state"), "the requested property name is written");
        // A blank value drops the property, so 'lob' never reaches the copy.
        assertTrue(values.stream().noneMatch("lob"::equals), "a blank-valued property is dropped");

        // The value reaches the table's right edge: left in its own column, the rest of the row would read as
        // cells of the properties section rather than as one value.
        var property = copyView.source.get(1);
        assertEquals("state", property.get(1).value());
        assertEquals(copyView.getWidth() - 2, property.get(2).colspan());
    }

    @Test
    void theCopyIsStampedAsCreated(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        when(systemPropertiesService.onCreate()).thenReturn(Map.of("createdBy", "jane"));

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "BankLimitIndexCopy", List.of(new TableProperty("state", "AL")), destGrid,
                tables(source), null);

        // The copy is a new table, so it records its own author rather than inheriting the source's.
        var properties = resolve(projectDir, "BankLimitIndexCopy", "Copies").table().getProperties();
        assertEquals("jane", properties.getCreatedBy());
        assertEquals("AL", properties.getPropertyValueAsString("state"));
    }

    @Test
    void aDateTheSourceCarriesIsReadAndWrittenBackAsTheSameDate(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var sheet = sheetOf(source.table());
        writeProperty(source, "effectiveDate", "01/01/2009 12:00 AM");
        var dated = resolve(projectDir, "BankLimitIndex", sheet);
        var declaredDate = dated.table().getProperties().getEffectiveDate();

        // What the copy dialog is prefilled with: the date the source declares, in the form its picker reads.
        var prefilled = new TablePropertiesServiceImpl(mock(SystemPropertiesService.class), mock(TableFormatting.class)).read(dated.table());
        var effectiveDate = prefilled.stream().filter(property -> "effectiveDate".equals(property.name()))
                .findFirst().orElseThrow();
        assertEquals("2009-01-01", effectiveDate.value());

        // Sent back untouched, it is the same date again — and answers the same requests, so the copy is a new
        // version of the source rather than a table standing beside it.
        var destGrid = creator.sheetGridModel(dated.model(), "Copies");
        service.copyInto(dated.table(), "BankLimitIndex",
                List.of(effectiveDate, new TableProperty("version", "0.0.2")), destGrid, tables(dated), null);

        var copy = resolve(projectDir, "BankLimitIndex", "Copies").table().getProperties();
        assertEquals(declaredDate, copy.getEffectiveDate(), "the copy carries the date the source did");
        var replaced = resolve(projectDir, "BankLimitIndex", sheet).table().getProperties();
        assertEquals(Boolean.FALSE, replaced.getActive(), "the version it answers for steps aside");
    }

    @Test
    void aNewVersionTakesTheActiveRoleFromTheTableItReplaces(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var sourceSheet = sheetOf(source.table());

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "BankLimitIndex", List.of(new TableProperty("version", "0.0.2")), destGrid,
                tables(source), null);

        // Two active tables of one name do not compile, so the table the new version replaces steps aside.
        var replaced = resolve(projectDir, "BankLimitIndex", sourceSheet).table().getProperties();
        assertEquals(Boolean.FALSE, replaced.getActive(), "the replaced table is no longer active");
        assertEquals("0.0.1", replaced.getVersion(), "the replaced table keeps the version it stood for");

        var copy = resolve(projectDir, "BankLimitIndex", "Copies").table().getProperties();
        assertEquals("0.0.2", copy.getVersion(), "the copy is the new version");
        assertNotEquals(Boolean.FALSE, copy.getActive(), "the copy is the active version");
    }

    @Test
    void theRequestCannotWriteWhatOpenLStudioRecords(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        when(systemPropertiesService.onCreate()).thenReturn(Map.of("createdBy", "jane"));

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "BankLimitIndexCopy", List.of(new TableProperty("createdBy", "someone else")),
                destGrid, tables(source), null);

        // The author a table reports is the one who made it, whatever the request says.
        assertEquals("jane", resolve(projectDir, "BankLimitIndexCopy", "Copies").table().getProperties().getCreatedBy());
    }

    @Test
    void aVersionAnotherVersionAlreadyCarriesIsRefused(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "BankLimitIndex", List.of(new TableProperty("version", "0.0.2")), destGrid,
                tables(source), null);

        // The version the source stood for is carried by the table that stepped aside, so it is no longer free —
        // two versions under one number leave the engine unable to order them.
        var active = resolve(projectDir, "BankLimitIndex", "Copies");
        var table = active.table();
        var again = creator.sheetGridModel(active.model(), "Copies");
        var properties = List.of(new TableProperty("version", "0.0.1"));
        var moduleTables = tables(active);

        var refused = assertThrows(BadRequestException.class,
                () -> service.copyInto(table, "BankLimitIndex", properties, again, moduleTables, null));
        assertEquals("openl.error.400.table.copy.version.taken.message", refused.getErrorCode());
    }

    @Test
    void aCopyUnderAnotherNameLeavesTheSourceActive(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var sourceSheet = sheetOf(source.table());

        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        service.copyInto(source.table(), "BankLimitIndexCopy", List.of(new TableProperty("version", "0.0.2")),
                destGrid, tables(source), null);

        // A copy under another name is a table of its own, so nothing takes the source's place.
        var untouched = resolve(projectDir, "BankLimitIndex", sourceSheet).table().getProperties();
        assertNotEquals(Boolean.FALSE, untouched.getActive(), "a copy under another name leaves the source active");
    }

    @Test
    void aCopyAnsweringOtherRequestsLeavesTheSourceActive(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var dimensional = creator.sheetGridModel(source.model(), "Dimensional");
        service.copyInto(source.table(), "BankLimitIndex", List.of(new TableProperty("state", "AL")), dimensional,
                tables(source), null);

        var stateTable = resolve(projectDir, "BankLimitIndex", "Dimensional");
        var versions = creator.sheetGridModel(stateTable.model(), "Versions");
        service.copyInto(stateTable.table(), "BankLimitIndex", List.of(new TableProperty("version", "0.0.2")),
                versions, tables(stateTable), null);

        // The copy declares no state, so the engine dispatches it for other requests: it stands beside the table
        // it was copied from rather than replacing it, and that table must keep answering for 'AL'.
        var untouched = resolve(projectDir, "BankLimitIndex", "Dimensional").table().getProperties();
        assertNotEquals(Boolean.FALSE, untouched.getActive(), "a copy of another dispatch group replaces nothing");
    }

    @Test
    void theVersionTheSourceCarriesIsCopiedAsItStands(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var sheet = sheetOf(source.table());
        // A version written when a shorter form was documented as valid: the table must stay copyable.
        writeProperty(source, "version", "1.0");
        var carried = resolve(projectDir, "BankLimitIndex", sheet);

        var destGrid = creator.sheetGridModel(carried.model(), "Legacy");
        service.copyInto(carried.table(), "BankLimitIndexCopy", List.of(new TableProperty("version", "1.0")),
                destGrid, tables(carried), null);

        assertEquals("1.0", resolve(projectDir, "BankLimitIndexCopy", "Legacy").table().getProperties().getVersion());
    }

    @Test
    void aCopyAskedToBeInactiveLeavesTheSourceActive(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        var sourceSheet = sheetOf(source.table());

        service.copyInto(source.table(), "BankLimitIndex",
                List.of(new TableProperty("version", "0.0.2"), new TableProperty("active", "No")), destGrid,
                tables(source), null);

        // 'No' is one of the ways the engine reads false, so the copy is staged rather than taking over, and the
        // table that answers today must keep answering.
        var untouched = resolve(projectDir, "BankLimitIndex", sourceSheet).table().getProperties();
        assertNotEquals(Boolean.FALSE, untouched.getActive(), "a copy staged as inactive replaces nothing");
    }

    static Stream<Arguments> refusedCopies() {
        return Stream.of(
                arguments("a version the engine cannot read", "BankLimitIndex",
                        List.of(new TableProperty("version", "v2"))),
                arguments("a version that repeats the one it replaces", "BankLimitIndex",
                        List.of(new TableProperty("version", "0.0.1"))),
                arguments("the same version padded with spaces", "BankLimitIndex",
                        List.of(new TableProperty("version", " 0.0.1 "))),
                arguments("a version the source does not carry, under another name", "BankLimitIndexCopy",
                        List.of(new TableProperty("version", "1.0"))),
                arguments("a copy that keeps the name and says nothing else", "BankLimitIndex", null),
                arguments("a copy that keeps the name and answers the same requests, with no version of its own",
                        "BankLimitIndex", List.of(new TableProperty("category", "Limits"))),
                arguments("a version number too long for the engine to order by", "BankLimitIndexCopy",
                        List.of(new TableProperty("version", "2147483648.0.0"))));
    }

    /**
     * A copy that would leave two tables the engine cannot tell apart is refused.
     *
     * <p>Versions are ordered by their numbers, so a version of any other shape reads as the same version as every
     * other unreadable one. A version that repeats the one it replaces, and a copy that keeps the name while saying
     * nothing about itself, end the same way — the source declares no version, so it stands for the initial one.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedCopies")
    void aCopyLeavingTwoTablesIndistinguishableIsRefused(String refused, String newName,
            @Nullable List<TableProperty> properties, @TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var table = source.table();
        var destGrid = creator.sheetGridModel(source.model(), "Copies");

        var moduleTables = tables(source);

        assertThrows(BadRequestException.class,
                () -> service.copyInto(table, newName, properties, destGrid, moduleTables, null));
    }

    @ParameterizedTest
    @CsvSource({"effectiveDate, 2027-13-45", "state, Atlantis", "active, maybe"})
    void aValueItsPropertyCannotBeReadFromIsRefused(String name, String value, @TempDir Path projectDir)
            throws Exception {
        var source = bankLimitIndex(projectDir);
        var table = source.table();
        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        var properties = List.of(new TableProperty(name, value));
        var moduleTables = tables(source);

        var refused = assertThrows(BadRequestException.class,
                () -> service.copyInto(table, "BankLimitIndexCopy", properties, destGrid, moduleTables, null));
        assertEquals("openl.error.400.table.copy.property.invalid.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{name, value}, refused.getArgs());
    }

    @Test
    void aNewVersionMadeFromARetiredTableIsRefused(@TempDir Path projectDir) throws Exception {
        var source = bankLimitIndex(projectDir);
        var sheet = sheetOf(source.table());
        writeProperty(source, "active", "false");

        var retired = resolve(projectDir, "BankLimitIndex", sheet);
        var table = retired.table();
        var destGrid = creator.sheetGridModel(retired.model(), "Copies");
        var properties = List.of(new TableProperty("version", "0.0.2"));

        // The table that answers today is another one, so which version this copy would replace cannot be told.
        var moduleTables = tables(retired);

        assertThrows(BadRequestException.class,
                () -> service.copyInto(table, "BankLimitIndex", properties, destGrid, moduleTables, null));
    }

    /**
     * A definitions table is headed by its keyword and an optional name, which its module does not know by the name it
     * is declared under, so the copy is renamed through the header itself.
     */
    @ParameterizedTest
    @CsvSource({"Conditions MyConditions", "Actions MyActions", "Returns MyReturns", "Constants MyConstants",
            "Conditions", "Actions", "Returns", "Constants"})
    void aDefinitionsTableIsCopiedUnderTheNewName(String header, @TempDir Path projectDir) throws Exception {
        var keyword = header.split(" ")[0];
        var model = TableTestProjects.projectModel(projectDir, "Rules", sheet -> {
            TableTestProjects.row(sheet, 0, 0, header);
            TableTestProjects.row(sheet, 1, 0, "Integer", "MAX", "65");
        });
        var source = TableTestProjects.tableHeaded(model, header);
        var destGrid = creator.sheetGridModel(model, "Copies");

        service.copyInto(source, "Copied", null, destGrid, model.getTableSyntaxNodes(), null);

        var expected = keyword + " Copied";
        var copy = resolve(projectDir, expected).table();
        assertEquals(expected, String.valueOf(copy.getGridTable().getCell(0, 0).getStringValue()),
                "the header keeps the keyword and takes the new name");
    }

    /** A table that carries no properties has nothing a copy could be told from it by, so none is made. */
    @ParameterizedTest
    @CsvSource({"Datatype Person, Datatype", "Notes on the rates, Other"})
    void aTableThatCarriesNoPropertiesIsNotCopied(String header, String kind, @TempDir Path projectDir)
            throws Exception {
        var model = TableTestProjects.projectModel(projectDir, "Rules", sheet -> {
            TableTestProjects.row(sheet, 0, 0, header);
            TableTestProjects.row(sheet, 1, 0, "String", "name");
        });
        var source = TableTestProjects.tableHeaded(model, header);

        var request = copyRequest("Copied", null);

        var refused = assertThrows(BadRequestException.class, () -> TableCopyService.requireCopyable(source, request));

        assertEquals("openl.error.400.table.copy.kind.not-copyable.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{kind}, refused.getArgs());
    }

    /**
     * OpenL names a Test, a Run, a Properties and an Environment table on its own, so the copy of one is made without a
     * name, or under the name given: its header keeps the keyword and the table a test calls, and the module compiles
     * with both tables.
     */
    @ParameterizedTest
    @CsvSource({"Test hello, , Test hello", "Test hello helloChecks, , Test hello", "Run hello, , Run hello",
            "Run hello helloRun, , Run hello", "Properties, , Properties", "Properties Shared, , Properties",
            "Environment, , Environment", "Test hello, Checked, Test hello Checked",
            "Run hello helloRun, Checked, Run hello Checked", "Properties, Checked, Properties Checked",
            "Environment, Checked, Environment Checked"})
    void aTableOfAnOptionalNameIsCopiedWithOrWithoutOne(String header, @Nullable String name, String copyHeader,
            @TempDir Path projectDir) throws Exception {
        var model = optionallyNamed(projectDir, header);
        var source = TableTestProjects.tableHeaded(model, header);
        var request = copyRequest(name, null);
        TableCopyService.requireCopyable(source, request);

        service.copyInto(source, request.name(), request.properties(), creator.sheetGridModel(model, "Copies"),
                model.getTableSyntaxNodes(), null);

        var copy = resolve(projectDir, copyHeader, "Copies").table();
        assertEquals(copyHeader, copy.getGridTable().getCell(0, 0).getStringValue());
        assertEquals(source.getGridTable().getHeight(), copy.getGridTable().getHeight(), "the body is copied whole");
        assertNoErrors(projectDir);
    }

    /** The rows of a Properties table are its properties, and an Environment table has none to give. */
    @ParameterizedTest
    @CsvSource({"Properties, Properties", "Environment, Environment"})
    void aTableCopiedAsItStandsTakesNoProperties(String header, String kind, @TempDir Path projectDir)
            throws Exception {
        var source = TableTestProjects.tableHeaded(optionallyNamed(projectDir, header), header);

        var request = copyRequest(null, List.of());

        var refused = assertThrows(BadRequestException.class, () -> TableCopyService.requireCopyable(source, request));

        assertEquals("openl.error.400.table.copy.properties.not-applicable.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{kind}, refused.getArgs());
    }

    /** A table that carries its name in a signature, or whose module knows it by its name, needs a name for a copy. */
    @ParameterizedTest
    @CsvSource({"SmartRules String hello(String name)", "Constants"})
    void aCopyOfATableOfARequiredNameNeedsOne(String header, @TempDir Path projectDir) throws Exception {
        var model = optionallyNamed(projectDir, "Constants");
        var source = TableTestProjects.tableHeaded(model, header);

        var request = copyRequest(" ", null);

        var refused = assertThrows(BadRequestException.class, () -> TableCopyService.requireCopyable(source, request));

        assertEquals("openl.error.400.table.name.required.message", refused.getErrorCode());
    }

    /** A copy written without the check of its request still refuses to leave a signature without a name. */
    @Test
    void aSignatureIsNotLeftWithoutAName(@TempDir Path projectDir) throws Exception {
        var model = optionallyNamed(projectDir, "Constants");
        var source = TableTestProjects.tableHeaded(model, "SmartRules String hello(String name)");
        var destGrid = creator.sheetGridModel(model, "Copies");
        var moduleTables = model.getTableSyntaxNodes();

        var refused = assertThrows(BadRequestException.class,
                () -> service.copyInto(source, null, null, destGrid, moduleTables, null));

        assertEquals("openl.error.400.table.name.required.message", refused.getErrorCode());
    }

    /** A parameter whose type is named like the rule keeps its type: the copy renames the rule itself. */
    @Test
    void aCopyRenamesTheRuleAndNotAParameterTypeOfItsName(@TempDir Path projectDir) throws Exception {
        var header = "SmartRules Double Rate(String name, Rate rate)";
        var model = TableTestProjects.projectModel(projectDir, "Rules", sheet -> {
            TableTestProjects.row(sheet, 0, 0, "Datatype Rate");
            TableTestProjects.row(sheet, 1, 0, "Double", "value");
            TableTestProjects.row(sheet, 3, 0, header);
            TableTestProjects.row(sheet, 4, 0, "Name", "Result");
            TableTestProjects.row(sheet, 5, 0, "Ann", "1");
        });
        var source = TableTestProjects.tableHeaded(model, header);

        service.copyInto(source, "Rate2", null, creator.sheetGridModel(model, "Copies"), model.getTableSyntaxNodes(),
                null);

        var copy = resolve(projectDir, "Rate2", "Copies").table();
        assertEquals("SmartRules Double Rate2(String name, Rate rate)",
                copy.getGridTable().getCell(0, 0).getStringValue());
        assertNoErrors(projectDir);
    }

    /** A rule, and under it the table of the given header with the rows its kind takes. */
    private static ProjectModel optionallyNamed(Path projectDir, String header) throws Exception {
        return TableTestProjects.projectModel(projectDir, "Rules", sheet -> {
            TableTestProjects.row(sheet, 0, 0, "SmartRules String hello(String name)");
            TableTestProjects.row(sheet, 1, 0, "Name", "Greeting");
            TableTestProjects.row(sheet, 2, 0, "Ann", "Hi");
            TableTestProjects.row(sheet, 4, 0, header);
            switch (header.split(" ")[0]) {
                case "Test" -> {
                    TableTestProjects.row(sheet, 5, 0, "name", "_res_");
                    TableTestProjects.row(sheet, 6, 0, "Ann", "Hi");
                }
                case "Run" -> {
                    TableTestProjects.row(sheet, 5, 0, "name");
                    TableTestProjects.row(sheet, 6, 0, "Ann");
                }
                case "Properties" -> TableTestProjects.row(sheet, 5, 0, "scope", "Category");
                case "Environment" -> TableTestProjects.row(sheet, 5, 0, "import", "java.util");
                default -> TableTestProjects.row(sheet, 5, 0, "Integer", "MAX", "65");
            }
        });
    }

    /** The module of the project compiles without an error. */
    private static void assertNoErrors(Path projectDir) {
        var errors = TableTestProjects.projectModel(projectDir).getModuleMessages().stream()
                .filter(message -> message.getSeverity() == Severity.ERROR)
                .map(OpenLMessage::getSummary)
                .toList();
        assertEquals(List.of(), errors, "the module compiles with the copy");
    }

    private static CopyTableRequest copyRequest(@Nullable String name, @Nullable List<TableProperty> properties) {
        return new CopyTableRequest("Rules", "Copies", null, name, properties);
    }

    /** Cells match on everything but their address: value, spans, covered flag and style. */
    private static void assertSameCell(RawTableCell expected, RawTableCell actual, int row, int column) {
        var at = " at " + row + "," + column;
        // deepEquals so a typed array column (String[]) is compared by content, not by reference.
        assertTrue(Objects.deepEquals(expected.value(), actual.value()),
                "value" + at + ": " + expected.value() + " vs " + actual.value());
        assertEquals(expected.colspan(), actual.colspan(), "colspan" + at);
        assertEquals(expected.rowspan(), actual.rowspan(), "rowspan" + at);
        assertEquals(expected.covered(), actual.covered(), "covered" + at);
        assertEquals(expected.style(), actual.style(), "style" + at);
    }

    private static RawTableCell cell(RawTableView view, int row, int column) {
        return view.source.get(row).get(column);
    }

    /** Writes a property onto the table itself, the way a table already in the repository carries one. */
    private void writeProperty(ResolvedTable table, String name, String value) {
        var grid = table.table().getGridTable();
        grid.edit();
        try {
            new TableEditorModel(table.table()).setProperty(name, TablePropertyText.parse(BUILT_IN, name, value));
        } finally {
            grid.stopEditing();
        }
        TableWriter.saveWorkbook(creator.sheetGridModel(table.model(), sheetOf(table.table())));
    }

    private static String sheetOf(IOpenLTable table) {
        return table.getSyntaxNode().getXlsSheetSourceCodeModule().getSheetName();
    }

    /** The fixture's {@code BankLimitIndex}, in a project directory of its own. */
    @Test
    void formatsACopyInTheRolesItsModuleGivesWhenTheSourceHasNone(@TempDir Path projectDir) throws Exception {
        var formatting = mock(TableFormatting.class);
        when(formatting.onSave()).thenReturn(true);
        var formatted = new TableCopyServiceImpl(systemPropertiesService, new TableVersionService(), formatting);
        var source = bankLimitIndex(projectDir);
        var destGrid = creator.sheetGridModel(source.model(), "Copies");
        // Saved since its compile, the workbook leaves the source no regions of its last compile to take.
        TableWriter.saveWorkbook(destGrid);

        formatted.copyInto(source.table(), "BankLimitIndexCopy", null, destGrid, tables(source),
                source.model().compiledModuleOf(source.model().getXlsModuleNode()));

        var copy = resolve(projectDir, "BankLimitIndexCopy").table().getGridTable().getRegion();
        assertEquals("Title", TableTestProjects.styleNameAt(projectDir.resolve("BankLimits.xlsx"), "Copies",
                copy.getTop(), copy.getLeft()), "The header of the copy takes the style of the signature");
    }

    private static ResolvedTable bankLimitIndex(Path projectDir) throws Exception {
        Files.copy(FIXTURE, projectDir.resolve("BankLimits.xlsx"));
        return resolve(projectDir, "BankLimitIndex");
    }

    private static ResolvedTable resolve(Path projectDir, String name) throws Exception {
        return resolve(projectDir, name, null);
    }

    /** The table whose header names it, on that sheet when one is named: a copy may keep the source's name. */
    private static ResolvedTable resolve(Path projectDir, String name, @Nullable String sheetName) throws Exception {
        var module = ProjectResolver.getInstance().resolve(projectDir).getModules().getFirst();
        var projectModel = new ProjectModel(mock(WebStudio.class), null);
        projectModel.setModuleInfo(module);
        for (TableSyntaxNode tsn : projectModel.getAllTableSyntaxNodes()) {
            var table = new TableSyntaxNodeAdapter(tsn);
            var header = String.valueOf(table.getGridTable().getCell(0, 0).getStringValue());
            if (header.contains(name) && (sheetName == null || sheetName.equals(sheetOf(table)))) {
                return new ResolvedTable(table, projectModel);
            }
        }
        throw new IllegalStateException(name + " not found in the fixture");
    }

    /** The tables the module compiles, which a new version is checked against. */
    private static TableSyntaxNode[] tables(ResolvedTable resolved) {
        return resolved.model().getTableSyntaxNodes();
    }

    private record ResolvedTable(IOpenLTable table, ProjectModel model) {
    }
}
