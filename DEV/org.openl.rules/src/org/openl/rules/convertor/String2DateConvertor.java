package org.openl.rules.convertor;

import java.text.ParseException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalQueries;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.jspecify.annotations.Nullable;

class String2DateConvertor implements IString2DataConvertor<Date> {

    /**
     * By default, Excel determines the century by using a cutoff year of 2029. See:
     * https://learn.microsoft.com/en-us/office/troubleshoot/excel/two-digit-year-numbers#the-2029-rule
     */
    private static final LocalDate BASE_DATE = LocalDate.of(1930, 1, 1);

    /**
     * The US date with a two-digit year, which takes the century as Excel does.
     */
    private static final DateTimeFormatter TWO_DIGIT_YEAR = new DateTimeFormatterBuilder().appendPattern("M/d/")
            .appendValueReduced(ChronoField.YEAR, 2, 2, BASE_DATE)
            .parseStrict()
            .toFormatter(LocaleDependConvertor.getLocale());

    /**
     * The other forms of a date, in the order they are tried.
     */
    private static final List<DateTimeFormatter> FORMATS = List.of(
            toFormatter(new DateTimeFormatterBuilder().appendPattern("y-M-d['T'H:m[:s[.")
                    .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, false)
                    .appendPattern("]][X]]")),
            toFormatter(new DateTimeFormatterBuilder().appendPattern("y-M-d['T'H:m[:s[.")
                    .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, false)
                    .appendPattern("]][XXX]]")),
            toFormatter(new DateTimeFormatterBuilder().appendPattern("M/d/y[ H:m[:s]]")),
            toFormatter(new DateTimeFormatterBuilder().appendPattern("M/d/y hh:mm a")));

    private static DateTimeFormatter toFormatter(DateTimeFormatterBuilder builder) {
        return builder.parseStrict().toFormatter(LocaleDependConvertor.getLocale());
    }

    @Override
    public Date parse(String data, String format) {
        if (data == null) {
            return null;
        }
        if (format != null) {
            var df = new SimpleDateFormat(format, LocaleDependConvertor.getLocale());
            try {
                return df.parse(data);
            } catch (ParseException e) {
                throw new IllegalArgumentException(
                        "Cannot convert '%s' to date type using: '%s' format".formatted(data, format));
            }
        }

        // Special case for the two digit year in US format.
        if (parseWhole(data, TWO_DIGIT_YEAR) instanceof TemporalAccessor parsed
                && parsed.query(TemporalQueries.localDate()) instanceof LocalDate date) {
            var localDateTime = date.atTime(0, 0);
            return Date.from(localDateTime.toInstant(ZoneId.systemDefault().getRules().getOffset(localDateTime)));
        }

        for (var parser : FORMATS) {
            var date = parsePattern(data, parser);
            if (date != null) {
                return date;
            }
        }
        throw new IllegalArgumentException("Cannot convert '%s' to Date type".formatted(data));
    }

    private static Date parsePattern(String data, DateTimeFormatter parser) {
        try {
            var result = parseWhole(data, parser);
            if (result == null) {
                return null;
            }
            var date = result.query(TemporalQueries.localDate());
            var time = result.query(TemporalQueries.localTime());

            var cal = Calendar.getInstance();
            cal.clear();
            cal.set(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());

            if (time != null) {
                cal.set(Calendar.HOUR_OF_DAY, time.getHour());
                cal.set(Calendar.MINUTE, time.getMinute());
                cal.set(Calendar.SECOND, time.getSecond());
                cal.set(Calendar.MILLISECOND, time.getNano() / 1_000_000);
            }

            if (result.isSupported(ChronoField.OFFSET_SECONDS)) {
                cal.set(Calendar.ZONE_OFFSET, result.get(ChronoField.OFFSET_SECONDS) * 1_000);
                cal.set(Calendar.DST_OFFSET, 0);
            }

            return cal.getTime();
        } catch (Exception ignore) {
            return null;
        }
    }

    /**
     * Reads the whole text in the form, without the cost of an exception for a text in another form.
     *
     * @return the date and the time read, or {@code null} when the text is not in the form
     */
    private static @Nullable TemporalAccessor parseWhole(String data, DateTimeFormatter parser) {
        var position = new ParsePosition(0);
        var result = (TemporalAccessor) parser.toFormat().parseObject(data, position);
        return result != null && position.getIndex() == data.length() ? result : null;
    }
}
