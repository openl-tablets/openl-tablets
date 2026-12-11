package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.service.tables.TableTestProjects;

/**
 * A lookup table is read as its columns only when each column of values takes one column of the sheet, its titles
 * name each column once, and no two columns under one title are titled alike. Any other one is read as the grid it
 * is: its rows would read values under the wrong columns, and writing them back would take a column out, add one or
 * overwrite one.
 *
 * @author Yury Molchan
 */
class LookupShapeTest {

    @TempDir
    Path tempDir;

    @Test
    void readsTheColumnsOfALookupWhoseGroupAndTitlesAreMerged() throws Exception {
        var table = lookup("grouped", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "make", "year", "year");
            TableTestProjects.row(sheet, 3, 1, null, "2020", "2021");
            TableTestProjects.row(sheet, 4, 1, "Audi", "100", "110");
            TableTestProjects.row(sheet, 5, 1, null, "120", "130");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
            TableTestProjects.merge(sheet, 2, 3, 1, 1);
            TableTestProjects.merge(sheet, 2, 2, 2, 3);
            TableTestProjects.merge(sheet, 4, 5, 1, 1);
        });

        assertTrue(new LookupTableReader().supports(table));
    }

    @Test
    void readsAsTheGridALookupWhoseColumnTakesTwoColumns() throws Exception {
        var table = lookup("wide", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "make", null, "year", "year");
            TableTestProjects.row(sheet, 3, 1, null, null, "2020", "2021");
            TableTestProjects.row(sheet, 4, 1, "Audi", null, "100", "110");
            TableTestProjects.merge(sheet, 1, 1, 1, 4);
            TableTestProjects.merge(sheet, 2, 3, 1, 2);
            TableTestProjects.merge(sheet, 2, 2, 3, 4);
            TableTestProjects.merge(sheet, 4, 4, 1, 2);
        });

        // Read as columns, the year 2020 would read Audi, and the year 2021 would be written out of the table
        assertFalse(new LookupTableReader().supports(table));
    }

    @Test
    void readsAsTheGridALookupTitlingTwoColumnsAlike() throws Exception {
        var table = lookup("twice", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "make", "year", "year");
            TableTestProjects.row(sheet, 3, 1, null, "2020", "2020");
            TableTestProjects.row(sheet, 4, 1, "Audi", "100", "110");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
            TableTestProjects.merge(sheet, 2, 3, 1, 1);
            TableTestProjects.merge(sheet, 2, 2, 2, 3);
        });

        // Read as columns, both columns 2020 would read 110, and writing them back would put 110 in both
        assertFalse(new LookupTableReader().supports(table));
    }

    @Test
    void readsAsTheGridALookupWithTwoRowsOfValuesUnderATitle() throws Exception {
        var table = lookup("twoRows", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year, String month)");
            TableTestProjects.row(sheet, 2, 1, "make", "year", "year");
            TableTestProjects.row(sheet, 3, 1, null, "2020", "2021");
            TableTestProjects.row(sheet, 4, 1, null, "Jan", "Feb");
            TableTestProjects.row(sheet, 5, 1, "Audi", "100", "110");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
            TableTestProjects.merge(sheet, 2, 4, 1, 1);
            TableTestProjects.merge(sheet, 2, 2, 2, 3);
        });

        // Read as columns, the rows of values would read as four columns, and writing them back would add two
        assertFalse(new LookupTableReader().supports(table));
    }

    @Test
    void readsAsTheGridALookupWithAColumnOfValuesTheTitlesLeaveOut() throws Exception {
        var table = lookup("untitled", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "SmartLookup String Price(String make, String year)");
            TableTestProjects.row(sheet, 2, 1, "make", "year");
            TableTestProjects.row(sheet, 3, 1, null, "2020", "2021");
            TableTestProjects.row(sheet, 4, 1, "Audi", "100", "110");
            TableTestProjects.merge(sheet, 1, 1, 1, 3);
            TableTestProjects.merge(sheet, 2, 3, 1, 1);
        });

        // Read as columns, the year 2021 would be left out, and writing the rows back would take it out
        assertFalse(new LookupTableReader().supports(table));
    }

    private IOpenLTable lookup(String name, Consumer<Sheet> content) throws Exception {
        var model = TableTestProjects.projectModel(tempDir.resolve(name), "Rules", content);
        return TableTestProjects.table(model, "Price");
    }
}
