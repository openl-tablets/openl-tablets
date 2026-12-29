package org.openl.rules.helpers;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.util.Dates;

/**
 * {@code getValues} of a vocabulary is computed when the rules compile, and still gives every call an array of its
 * own (EPBDS-13968).
 *
 * @author Yury Molchan
 */
class VocabularyValuesTest {

    public interface Rules {
        String[] regions();

        Integer[] levels();

        int[] sizes();

        String[] changed();

        Boolean known(String code);

        Integer count();

        Date[] holidays();

        Boolean isHoliday(Date day);
    }

    private static Rules rules;

    @BeforeAll
    static void compile(@TempDir Path project) throws IOException {
        Files.writeString(project.resolve("Region.md"), vocabulary("Region <String>", "North", "South", "East"));
        Files.writeString(project.resolve("Level.md"), vocabulary("Level <Integer>", "3", "1", "2"));
        Files.writeString(project.resolve("Size.md"), vocabulary("Size <int>", "10", "20"));
        Files.writeString(project.resolve("sizes.md"), sheet("int[] sizes()", "= getValues(Size)"));
        Files.writeString(project.resolve("regions.md"), sheet("String[] regions()", "= getValues(Region)"));
        Files.writeString(project.resolve("levels.md"), sheet("Integer[] levels()", "= getValues(Level)"));
        Files.writeString(project.resolve("changed.md"), """
            ---
            table: Spreadsheet String[] changed()
            ---

            | Step   | Value                    |
            |--------|--------------------------|
            | All    | `= getValues(Region)`    |
            | Change | `= $All[0] = "West"`     |
            | Result | `= $All`                 |
            """);
        Files.writeString(project.resolve("known.md"),
                sheet("Boolean known(String code)", "= contains(getValues(Region), code)"));
        Files.writeString(project.resolve("count.md"), sheet("Integer count()", "= length(getValues(Region))"));
        Files.writeString(project.resolve("Holiday.md"),
                vocabulary("Holiday <Date>", "01/01/2026", "12/25/2026"));
        Files.writeString(project.resolve("holidays.md"), sheet("Date[] holidays()", "= getValues(Holiday)"));
        Files.writeString(project.resolve("isHoliday.md"),
                sheet("Boolean isHoliday(Date day)", "= contains(getValues(Holiday), day)"));
        rules = new RulesEngineFactory<>(project.toString(), Rules.class).newEngineInstance();
    }

    private static String vocabulary(String header, String... values) {
        var table = new StringBuilder("""
            ---
            table: Datatype %s
            ---

            | %s |
            |---|
            """.formatted(header, values[0]));
        for (var i = 1; i < values.length; i++) {
            table.append("| %s |%n".formatted(values[i]));
        }
        return table.toString();
    }

    private static String sheet(String header, String formula) {
        return """
            ---
            table: Spreadsheet %s
            ---

            | Step   | Value  |
            |--------|--------|
            | Result | `%s`   |
            """.formatted(header, formula);
    }

    @Test
    void givesTheValuesInTheOrderTheyAreDeclared() {
        assertArrayEquals(new String[]{"North", "South", "East"}, rules.regions());
        assertArrayEquals(new Integer[]{3, 1, 2}, rules.levels());
    }

    @Test
    void aVocabularyOfAPrimitiveTypeGivesAnArrayOfThatType() {
        var first = rules.sizes();
        first[0] = -1;

        assertArrayEquals(new int[]{10, 20}, rules.sizes());
    }

    @Test
    void everyCallGetsAnArrayOfItsOwn() {
        var first = rules.regions();
        first[1] = "changed by the caller";

        assertNotSame(first, rules.regions());
        assertArrayEquals(new String[]{"North", "South", "East"}, rules.regions());
    }

    @Test
    void aRuleThatChangesItsArrayChangesNoOtherCall() {
        assertArrayEquals(new String[]{"West", "South", "East"}, rules.changed());
        assertArrayEquals(new String[]{"West", "South", "East"}, rules.changed());
        assertArrayEquals(new String[]{"North", "South", "East"}, rules.regions());
    }

    @Test
    void aFunctionThatOnlyReadsTheValuesGivesTheSameResult() {
        assertTrue(rules.known("South"));
        assertFalse(rules.known("West"));
        assertFalse(rules.known(null));
        assertEquals(3, rules.count());
    }

    @Test
    void aVocabularyOfDatesGivesItsValues() {
        var newYear = Dates.Date(2026, 1, 1);
        var christmas = Dates.Date(2026, 12, 25);

        var first = rules.holidays();
        assertArrayEquals(new Date[]{newYear, christmas}, first);
        first[0] = null;
        assertArrayEquals(new Date[]{newYear, christmas}, rules.holidays());

        assertTrue(rules.isHoliday(christmas));
        assertFalse(rules.isHoliday(Dates.Date(2026, 12, 26)));
    }
}
