package org.openl.rules.convertor;

import java.text.ParsePosition;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.TemporalQuery;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

/**
 * Reads a date or a time from a text written in the ISO form or in the US form.
 *
 * <p>A value the calendar does not have, such as {@code 2/30/2026}, is an error. It is not moved to another day.
 *
 * @param <T> the type of the date or the time
 */
final class String2TemporalConvertor<T> implements IString2DataConvertor<T> {

    static final String2TemporalConvertor<LocalDate> LOCAL_DATE = new String2TemporalConvertor<>("LocalDate",
            LocalDate::from,
            DateTimeFormatter.ISO_LOCAL_DATE,
            "M/d/uuuu");
    static final String2TemporalConvertor<LocalTime> LOCAL_TIME = new String2TemporalConvertor<>("LocalTime",
            LocalTime::from,
            DateTimeFormatter.ISO_LOCAL_TIME,
            "h:mm a");
    static final String2TemporalConvertor<ZonedDateTime> ZONED_DATE_TIME = new String2TemporalConvertor<>(
            "ZonedDateTime",
            ZonedDateTime::from,
            DateTimeFormatter.ISO_DATE_TIME,
            "M/d/uuuu h:mm a VV");
    static final String2TemporalConvertor<Instant> INSTANT = new String2TemporalConvertor<>("Instant",
            Instant::from,
            DateTimeFormatter.ISO_INSTANT,
            "M/d/uuuu h:mm a VV");

    private final String typeName;
    private final TemporalQuery<T> query;
    private final List<DateTimeFormatter> supportedFormats;

    private String2TemporalConvertor(String typeName, TemporalQuery<T> query, DateTimeFormatter iso, String us) {
        this.typeName = typeName;
        this.query = query;
        this.supportedFormats = List.of(iso,
                DateTimeFormatter.ofPattern(us, Locale.US).withResolverStyle(ResolverStyle.STRICT));
    }

    @Override
    public @Nullable T parse(String data, String format) {
        // format - ignore this parameter
        if (data == null) {
            return null;
        }
        for (DateTimeFormatter dtFormat : supportedFormats) {
            var value = parseWhole(data, dtFormat, query);
            if (value != null) {
                return value;
            }
        }
        throw new IllegalArgumentException("Cannot convert '%s' to %s type".formatted(data, typeName));
    }

    /**
     * Reads the whole text in the form, without the cost of an exception for a text in another form.
     *
     * @return the value read, or {@code null} when the text is not in the form or does not make a value of the type
     */
    @SuppressWarnings("unchecked")
    static <V> @Nullable V parseWhole(String data, DateTimeFormatter format, TemporalQuery<V> query) {
        var position = new ParsePosition(0);
        var value = (V) format.toFormat(query).parseObject(data, position);
        return position.getIndex() == data.length() ? value : null;
    }
}
