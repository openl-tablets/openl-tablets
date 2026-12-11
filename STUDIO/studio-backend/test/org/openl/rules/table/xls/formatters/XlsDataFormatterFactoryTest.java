package org.openl.rules.table.xls.formatters;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.table.ICell;
import org.openl.rules.table.formatters.ArrayFormatter;
import org.openl.rules.table.formatters.FormulaFormatter;
import org.openl.rules.table.ui.ICellStyle;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.formatters.BooleanFormatter;
import org.openl.util.formatters.DefaultFormatter;
import org.openl.util.formatters.EnumFormatter;
import org.openl.util.formatters.NumberFormatter;

class XlsDataFormatterFactoryTest {

    private static final Date JANUARY_31 = Date.from(LocalDate.of(2024, Month.JANUARY, 31)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant());

    @Test
    void hasNoFormatterForACellOfNoKnownType() {
        assertNull(XlsDataFormatterFactory.getFormatter(cell("0.00"), null));
        assertNull(XlsDataFormatterFactory.getFormatter(cell("0.00"), new CellMetaInfo(null, false)));
    }

    @Test
    void formatsANumberAsTheCellShowsIt() {
        var formatter = XlsDataFormatterFactory.getFormatter(cell("#,##0.00"), meta(Double.class, false));

        assertInstanceOf(XlsNumberFormatter.class, formatter);
        assertEquals("1,234.50", formatter.format(1234.5));
    }

    @Test
    void readsTheSpaceOfAFractionFormatWrittenAsAText() {
        var formatter = XlsDataFormatterFactory.getFormatter(cell("#\" \"?/?"), meta(Double.class, false));

        assertEquals("1 1/2", formatter.format(1.5));
    }

    @Test
    void formatsANumberOfACellWithoutStyleByDefault() {
        var formatter = XlsDataFormatterFactory.getFormatter(mock(ICell.class), meta(Integer.class, false));

        assertInstanceOf(NumberFormatter.class, formatter);
    }

    @Test
    void formatsADateAsTheCellShowsIt() {
        var formatter = XlsDataFormatterFactory.getFormatter(cell("yyyy-mm-dd"), meta(LocalDate.class, false));

        assertInstanceOf(XlsDateFormatter.class, formatter);
        assertEquals("2024-01-31", formatter.format(JANUARY_31));
    }

    @ParameterizedTest
    @ValueSource(strings = {"General", " "})
    void formatsADateOfAGeneralCellInTheDefaultFormat(String format) {
        var formatter = XlsDataFormatterFactory.getFormatter(cell(format), meta(Date.class, false));

        assertInstanceOf(XlsDateFormatter.class, formatter);
        assertEquals("1/31/24", formatter.format(JANUARY_31));
    }

    @Test
    void hasNoDateFormatterForACellWithoutStyle() {
        assertNull(XlsDataFormatterFactory.getFormatter(mock(ICell.class), meta(Date.class, false)));
    }

    @Test
    void formatsOtherTypesByTheirKind() {
        assertInstanceOf(BooleanFormatter.class,
                XlsDataFormatterFactory.getFormatter(cell("General"), meta(Boolean.class, false)));
        assertInstanceOf(EnumFormatter.class,
                XlsDataFormatterFactory.getFormatter(cell("General"), meta(DayOfWeek.class, false)));
        assertInstanceOf(DefaultFormatter.class,
                XlsDataFormatterFactory.getFormatter(cell("General"), meta(String.class, false)));
    }

    @Test
    void formatsEachValueOfACellOfSeveralValues() {
        var formatter = XlsDataFormatterFactory.getFormatter(cell("0.0"), meta(Double.class, true));

        var array = assertInstanceOf(ArrayFormatter.class, formatter);
        assertInstanceOf(XlsNumberFormatter.class, array.getElementFormat());
    }

    @ParameterizedTest
    @ValueSource(classes = {Date.class, LocalDate.class, LocalDateTime.class, ZonedDateTime.class, Instant.class})
    void readsEachDateOfACellOfSeveralDates(Class<?> type) {
        var formatter = XlsDataFormatterFactory.getFormatter(cell("yyyy-mm-dd"), meta(type, true));

        assertArrayEquals(new Object[]{JANUARY_31, JANUARY_31}, (Object[]) formatter.parse("2024-01-31,2024-01-31"));
    }

    @Test
    void hasNoDateFormatterForACellOfSeveralDatesWithoutStyle() {
        assertNull(XlsDataFormatterFactory.getFormatter(mock(ICell.class), meta(LocalDate.class, true)));
    }

    @Test
    void formatsTheResultOfAFormula() {
        var cell = cell("0.0");
        when(cell.getFormula()).thenReturn("SUM(A1:A3)");

        var formatter = XlsDataFormatterFactory.getFormatter(cell, meta(Double.class, false));

        assertInstanceOf(FormulaFormatter.class, formatter);
    }

    private static ICell cell(String format) {
        var style = mock(ICellStyle.class);
        when(style.getFormatString()).thenReturn(format);
        var cell = mock(ICell.class);
        when(cell.getStyle()).thenReturn(style);
        return cell;
    }

    private static CellMetaInfo meta(Class<?> type, boolean multiValue) {
        return new CellMetaInfo(JavaOpenClass.getOpenClass(type), multiValue);
    }
}
