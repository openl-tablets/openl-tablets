package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.service.tables.TableTestProjects;

/**
 * A SmartRules table is read as its rules only when its signature holds its whole header, each of its columns has a
 * title and takes one sheet column, or two for a range, and no two columns share a title. Any other one is read as the grid it is:
 * its model has no shape for such a header or column, and keys a value by the title of its column.
 *
 * @author Yury Molchan
 */
class SmartRulesShapeTest {

    @TempDir
    Path tempDir;

    @Test
    void readsTheRangeOfAColumnTitledOverTwoColumns() throws Exception {
        var table = rules("range", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Integer age)");
            TableTestProjects.row(sheet, 2, 1, "Age", null, "Price");
            TableTestProjects.row(sheet, 3, 1, "18", "65", "low");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
            TableTestProjects.merge(sheet, 2, 2, 1, 2);
        });

        var rules = new SmartRulesTableReader().read(table).rules;

        var age = (Map<?, ?>) rules.getFirst().get("Age");
        assertEquals("18", String.valueOf(age.get("min")));
        assertEquals("65", String.valueOf(age.get("max")));
    }

    @Test
    void readsAsTheGridASmartRulesWhoseColumnTakesThreeColumns() throws Exception {
        var table = rules("wide", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Integer age)");
            TableTestProjects.row(sheet, 2, 1, "Age", null, null, "Price");
            TableTestProjects.row(sheet, 3, 1, "18", null, null, "low");
            TableTestProjects.merge(sheet, 1, 1, 1, 4);
            TableTestProjects.merge(sheet, 2, 2, 1, 3);
            TableTestProjects.merge(sheet, 3, 3, 1, 3);
        });

        // Read as rules, the table would fail to be read at all
        assertFalse(new SmartRulesTableReader().supports(table));
    }

    @Test
    void readsAsTheGridASmartRulesTitlingTwoColumnsAlike() throws Exception {
        var table = rules("twice", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Integer age)");
            TableTestProjects.row(sheet, 2, 1, "Age", "Age", "Price");
            TableTestProjects.row(sheet, 3, 1, ">= 18", "< 65", "low");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
        });

        // Read as rules, both columns Age would read < 65, and writing them back would put < 65 in both
        assertFalse(new SmartRulesTableReader().supports(table));
    }

    @Test
    void readsAsTheGridASmartRulesWhoseHeaderSaysMoreThanItsSignature() throws Exception {
        var table = rules("collectAs", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules Collect as String List Price(String make)");
            TableTestProjects.row(sheet, 2, 1, "Make", "Price");
            TableTestProjects.row(sheet, 3, 1, "Audi", "low");
            TableTestProjects.merge(sheet, 1, 1, 1, 2);
        });

        // Read as rules, the header would read as a table named String, and a write would lose the rest of it
        assertFalse(new SmartRulesTableReader().supports(table));
    }

    @Test
    void readsAsTheGridASmartRulesWithAColumnOfValuesWithoutATitle() throws Exception {
        var table = rules("untitled", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules Integer Price(Integer age)");
            TableTestProjects.row(sheet, 2, 1, "Age");
            TableTestProjects.row(sheet, 3, 1, "18", "= age * 2");
            TableTestProjects.merge(sheet, 1, 1, 1, 2);
        });

        // Read as rules, the untitled result would be left out, and writing the rules back would take it out
        assertFalse(new SmartRulesTableReader().supports(table));
    }

    @Test
    void readsAValueMergedOverRulesAsOneValueForEachOfThem() throws Exception {
        var table = rules("shared", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartRules String Price(Boolean used)");
            TableTestProjects.row(sheet, 2, 1, "Used", "Price");
            TableTestProjects.row(sheet, 3, 1, "TRUE", "low");
            TableTestProjects.row(sheet, 4, 1, null, "high");
            TableTestProjects.merge(sheet, 1, 1, 1, 2);
            TableTestProjects.merge(sheet, 3, 4, 1, 1);
        });

        var rules = new SmartRulesTableReader().read(table).rules;

        assertEquals(true, rules.get(0).get("Used"));
        assertEquals(true, rules.get(1).get("Used"));
    }

    private IOpenLTable rules(String name, Consumer<Sheet> content) throws Exception {
        var model = TableTestProjects.projectModel(tempDir.resolve(name), "Rules", content);
        return TableTestProjects.table(model, "Price");
    }
}
