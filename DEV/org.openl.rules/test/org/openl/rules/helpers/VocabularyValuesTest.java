package org.openl.rules.helpers;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.Date;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.binding.exception.DuplicatedFieldException;
import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.ConstantOpenFieldWrapper;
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

        Date start();

        Date[] terms();

        Boolean sameDate(Date a, Date b);

        Boolean differentDates(Date a, Date b);

        Boolean isHoliday(Date day);
    }

    private static Rules rules;
    private static XlsModuleOpenClass module;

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
        Files.writeString(project.resolve("Constants.md"), """
            ---
            table: Constants
            ---

            | Date   | START | 01/01/2026             |
            |--------|-------|------------------------|
            | Date[] | TERMS | 01/01/2026, 12/25/2026 |
            """);
        Files.writeString(project.resolve("terms.md"), sheet("Date[] terms()", "= TERMS"));
        Files.writeString(project.resolve("start.md"), sheet("Date start()", "= START"));
        Files.writeString(project.resolve("sameDate.md"), sheet("Boolean sameDate(Date a, Date b)", "= a ==== b"));
        Files.writeString(project.resolve("differentDates.md"),
                sheet("Boolean differentDates(Date a, Date b)", "= a !=== b"));
        var factory = new RulesEngineFactory<>(project.toString(), Rules.class);
        module = (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClass();
        rules = factory.newEngineInstance();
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
        first[0].setTime(0);
        assertTrue(rules.isHoliday(newYear));
        first[0] = null;
        assertArrayEquals(new Date[]{newYear, christmas}, rules.holidays());

        assertTrue(rules.isHoliday(christmas));
        assertFalse(rules.isHoliday(Dates.Date(2026, 12, 26)));
    }

    @Test
    void changingADateDoesNotChangeTheConstant() {
        rules.terms()[0].setTime(0);
        assertEquals(Dates.Date(2026, 1, 1), rules.terms()[0]);
        rules.start().setTime(0);
        assertEquals(Dates.Date(2026, 1, 1), rules.start());
    }

    @Test
    void strictComparisonUsesTheInstant() {
        assertTrue(rules.sameDate(rules.holidays()[0], rules.holidays()[0]));
        assertTrue(rules.sameDate(new Date(1), new Date(1)));
        assertFalse(rules.differentDates(new Date(1), new Date(1)));
        assertFalse(rules.sameDate(new Date(1), new Date(2)));
        assertTrue(rules.differentDates(null, new Date(0)));
        assertTrue(rules.sameDate(null, null));
    }

    @Test
    void inheritedDateArrayIsAcceptedOnlyForTheSameDeclaration() {
        var terms = (ConstantOpenField) module.getField("TERMS");
        module.addField(terms);
        module.addField(new ConstantOpenFieldWrapper(terms, terms.getType()));

        var other = new ConstantOpenField("TERMS", rules.terms(), terms.getValueAsString(), terms.getType(),
                module, null);
        assertThrows(DuplicatedFieldException.class, () -> module.addField(other));
    }

    @Test
    void strictDateComparisonIgnoresSubMillisecondPrecision() {
        var date = new Date(1);
        var stamp = new Timestamp(1);
        stamp.setNanos(1_000_001);
        assertTrue(rules.sameDate(stamp, date));
        assertTrue(rules.sameDate(date, stamp));
        assertFalse(rules.differentDates(stamp, new Timestamp(1)));
        assertTrue(rules.differentDates(stamp, new Timestamp(2)));
    }
}
