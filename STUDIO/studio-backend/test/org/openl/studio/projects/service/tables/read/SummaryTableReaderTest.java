package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.studio.projects.model.tables.SummaryTableView;
import org.openl.studio.projects.model.tables.TableKind;

/**
 * Verifies that a table is read with what tells it from the other versions of itself, and with the mark that says
 * it takes no part in the rules.
 *
 * <p>The module of the fixture writes one table in two versions, told apart by the line of business each works for,
 * one table of its own that is switched off, and one that declares a category beside the one the file name of the
 * module gives every table.
 */
class SummaryTableReaderTest {

    private final SummaryTableReader reader = new SummaryTableReader();

    private ProjectModel projectModel;

    @BeforeEach
    void writeModule(@TempDir Path projectDir) throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            carPrice(sheet, 1, "Banking", "Cheap");
            carPrice(sheet, 9, "Insurance", "Dear");

            row(sheet, 17, "Rules String Discount()");
            row(sheet, 18, "properties", "active", "false");
            row(sheet, 19, "", "None");

            // A table that is no method reads by its own header: a datatype is written as one.
            row(sheet, 21, "Datatype Bank");
            row(sheet, 22, "String", "name");

            // A table an author has only begun: a header with nothing under it.
            row(sheet, 24, "Spreadsheet ");

            // A table OpenL does not recognize: a note an author left beside the rules.
            row(sheet, 26, "Reviewed by the underwriters", "May");
            row(sheet, 27, "Rates", "confirmed");

            // A table declaring a category of its own, beside the one its module gives every table.
            row(sheet, 29, "Rules String Bonus()");
            row(sheet, 30, "properties", "category", "Bonuses");
            row(sheet, 31, "", "Ten");

            try (OutputStream out = Files.newOutputStream(projectDir.resolve("Pricing.xlsx"))) {
                workbook.write(out);
            }
        }
        // The module takes its category from its file name, which every table of it inherits.
        Files.writeString(projectDir.resolve("rules.xml"), """
                <project>
                    <name>Pricing</name>
                    <modules>
                        <module>
                            <name>Pricing</name>
                            <rules-root path="Pricing.xlsx"/>
                        </module>
                    </modules>
                    <properties-file-name-pattern>%category%</properties-file-name-pattern>
                </project>
                """);
        var module = ProjectResolver.getInstance().resolve(projectDir).getModules().getFirst();
        projectModel = new ProjectModel(mock(WebStudio.class), null);
        projectModel.setModuleInfo(module);
    }

    @Test
    void tellsEveryVersionOfATableByTheDimensionsThatTellThemApart() {
        var versions = tables("CarPrice");

        assertEquals(List.of("Banking", "Insurance"),
                versions.stream().map(table -> ((String[]) table.dimensions.get("lob"))[0]).sorted().toList());
        versions.forEach(table -> assertEquals(List.of("lob"), List.copyOf(table.dimensions.keySet())));
        // The versions of one table are gathered under the signature they share.
        assertEquals(List.of("CarPrice(java.lang.String)"),
                versions.stream().map(table -> table.overloadGroup).distinct().toList());
    }

    @Test
    void saysNoDimensionsOfATableThatHasNoOtherVersion() {
        var discount = tables("Discount").getFirst();

        assertNull(discount.dimensions);
        assertNull(discount.overloadGroup);
        assertEquals("Discount", discount.name);
    }

    @Test
    void readsATableThatIsNoMethodByTheHeaderItIsWrittenWith() {
        var bank = tables("Bank").getFirst();

        // The word naming the kind is left out, as it is for a method; the kind is reported beside the table.
        assertEquals("Bank", bank.signature);
        assertEquals(TableKind.DATATYPE, bank.kind);
    }

    @Test
    void saysNothingAboutVersionsWhenItIsNotAskedWithTheDictionary() {
        var read = projectModel.getAllTableSyntaxNodes()
                .stream()
                .map(TableSyntaxNodeAdapter::new)
                .map(reader::read)
                .filter(table -> "CarPrice".equals(table.name))
                .toList();

        assertEquals(List.of(), read.stream().map(table -> table.dimensions).filter(Objects::nonNull).toList());
    }

    @Test
    void readsATableWrittenAsAHeaderAlone() {
        // Every table of the module is read on the way to this one: the unfinished table is listed by its kind
        // with the others, rather than failing the module's listing.
        assertEquals("Spreadsheet", tables("Spreadsheet").getFirst().tableType);
    }

    @Test
    void readsAFreeFormTableByWhatItsFirstCellSays() {
        var note = tables("Reviewed by the underwriters").getFirst();

        // No kind word starts it, so nothing of the first cell is a line of its own: the tree names the table by
        // the whole of it, and nothing is said in its place.
        assertNull(note.signature);
        assertEquals(TableKind.OTHER, note.kind);
    }

    @Test
    void marksTheTableThatIsSwitchedOff() {
        assertEquals(Boolean.FALSE, tables("Discount").getFirst().active);
        // Nothing is said about a table that takes part in the rules.
        tables("CarPrice").forEach(table -> assertNull(table.active));
    }

    @Test
    void saysTheCategoryATableIsFiledUnderInheritedOneIncluded() {
        // Discount declares no category and is filed under the one the file name of its module gives it, not under
        // the sheet it is written on.
        assertEquals("Pricing", tables("Discount").getFirst().category);
        // A category the table declares itself wins over the module's.
        assertEquals("Bonuses", tables("Bonus").getFirst().category);
        // The table's own properties keep only what it declares.
        assertNull(tables("Discount").getFirst().properties.get("category"));
    }

    /** The tables of the module carrying the given name, read with what the module knows about their versions. */
    private List<SummaryTableView> tables(String name) {
        var overloads = projectModel.getMethodNodesDictionary();
        return projectModel.getAllTableSyntaxNodes()
                .stream()
                .map(TableSyntaxNodeAdapter::new)
                .map(table -> reader.read(table, overloads))
                .filter(table -> name.equals(table.name))
                .toList();
    }

    /** Writes one version of the CarPrice table, the one working for the given line of business. */
    private static void carPrice(Sheet sheet, int firstRow, String lob, String price) {
        row(sheet, firstRow, "Rules String CarPrice(String make)");
        row(sheet, firstRow + 1, "properties", "lob", lob);
        row(sheet, firstRow + 2, "C1", "RET1");
        row(sheet, firstRow + 3, "make == c1", "value");
        row(sheet, firstRow + 4, "String c1", "String value");
        row(sheet, firstRow + 5, "Make", "Price");
        row(sheet, firstRow + 6, "Toyota", price);
    }

    private static void row(Sheet sheet, int rowIndex, String... values) {
        var row = sheet.createRow(rowIndex);
        for (var column = 0; column < values.length; column++) {
            if (values[column] != null) {
                row.createCell(column + 1).setCellValue(values[column]);
            }
        }
    }

    @Test
    void aFolderIsToldFromTheBaseFolderOnlyWhenTheyShareARoot() {
        var base = Path.of("/server/work").toAbsolutePath();
        var folder = Path.of("projects/Pricing");

        assertEquals(folder, SummaryTableReader.relativeTo(base, base.resolve(folder)));
        // No path leads from a folder with a root to one without: relativize() would fail, as between two drives.
        assertEquals(folder, SummaryTableReader.relativeTo(base, folder));
    }
}
