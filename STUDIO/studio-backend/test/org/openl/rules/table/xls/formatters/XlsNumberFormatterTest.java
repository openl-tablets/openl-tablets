package org.openl.rules.table.xls.formatters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.util.Locale;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class XlsNumberFormatterTest {

    @ParameterizedTest
    @CsvSource(delimiterString = "->", value = {
            "1234.5 | #,##0.00 -> 1,234.50",
            "0.125 | 0.0% -> 12.5%",
            "42 | General -> 42",
            "-7.5 | 0.00;(0.00) -> (7.50)",
            "1.5 | # ?/? -> 1 1/2",
            "0.5 | # ?/? -> 1/2",
            "-0.5 | # ?/? -> -1/2",
            "0.25 | # ??/?? -> 1/4",
            "-1.75 | # ???/??? -> -1 3/4",
            "0 | # ?/? -> 0"})
    void formatsANumberAsExcelShowsIt(String valueAndFormat, String shown) {
        var parts = valueAndFormat.split(" \\| ");
        var formatter = new XlsNumberFormatter(0, parts[1], new DataFormatter(Locale.US), Locale.US);

        assertEquals(shown, formatter.format(new BigDecimal(parts[0])));
    }

    @Test
    void formatsNoValueThatIsNotANumber() {
        var formatter = new XlsNumberFormatter(0, "0.00", new DataFormatter(Locale.US), Locale.US);

        assertNull(formatter.format("12"));
        assertNull(formatter.format(null));
    }

    @Test
    void readsANumber() {
        var formatter = new XlsNumberFormatter(0, "#,##0.00", new DataFormatter(Locale.US), Locale.US);

        assertEquals(1234.5, ((Number) formatter.parse("1234.5")).doubleValue());
    }
}
