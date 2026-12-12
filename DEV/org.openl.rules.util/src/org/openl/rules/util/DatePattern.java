package org.openl.rules.util;

import java.text.ParsePosition;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.ResolverStyle;
import java.time.format.SignStyle;
import java.time.format.TextStyle;
import java.time.temporal.ChronoField;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalField;
import java.time.temporal.TemporalQueries;
import java.time.temporal.TemporalQuery;
import java.time.temporal.UnsupportedTemporalTypeException;
import java.time.temporal.WeekFields;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.EnumSet;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.CompiledValue;

/**
 * A parsed pattern of a date, which writes a date as text and reads a text as a date.
 *
 * <p>The pattern is written with the letters of {@link java.text.SimpleDateFormat}: {@code yyyy-MM-dd}. A blank
 * pattern is the default one: a date is written as {@code MM/dd/yyyy} and read as {@link Dates#toDate(String)} reads
 * it.
 *
 * <p>A text is read strictly: a day that the month does not have is no date, and neither is a date with a day of the
 * week it does not fall on. A year of one or two letters reads a year of exactly two digits within 80 years before
 * and 20 years after the current date, and any other year as written. The names of months, days of the week, eras,
 * halves of the day and time zones are read in any case, and a quoted text only as it is written.
 *
 * <p>Dates are written and read in the time zone of the server, unless the pattern reads a zone. The name of a zone
 * tells its standard time from its daylight saving time: {@code EST} and {@code EDT}. An offset written as a number
 * is taken before a name. A date before the year 1583 is written and read as a day of the calendar of that time, and
 * a date before the year 1901 at the standard time of the zone, as {@link Date} holds them.
 *
 * <p>What the pattern does not read is the start: of 1970, of the year, of the month, of the day. A pattern that reads
 * a week, a day of the week or a day of the year without a whole date gives the date the calendar completes them to,
 * where a week starts on Sunday: {@code YYYY-ww} reads the Sunday of the week.
 *
 * <p>A pattern is immutable: it holds nothing that changes, so any number of threads use one pattern.
 *
 * @author Yury Molchan
 */
@CompiledValue("Pattern")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class DatePattern {

    static final String DEFAULT = "MM/dd/yyyy";

    /** The weeks of the US calendar: a week starts on Sunday, and the first week of a year holds January 1. */
    private static final WeekFields WEEK = WeekFields.of(DayOfWeek.SUNDAY, 1);
    private static final String NUMBERS = "yYwWDdFuHkKhmsS";
    /** The letters of what a calendar completes to a date when the pattern reads no whole date. */
    private static final String COMPLETED_BY_CALENDAR = "YwWFEuD";
    private static final String DAYS_OF_WEEK = "Eu";
    private static final String DAYS = "dD";
    /** The letters of the fields a day of the week is needed to tell the date from. */
    private static final String WEEKS = "YwWF";
    /** Every field but the day of the week, which is checked once the century and the calendar are known. */
    private static final Set<TemporalField> ALL_BUT_DAY_OF_WEEK = allButDayOfWeek();
    private static final int MAX_WIDTH = 19;
    /** The most digits of a year read next to a year of two digits. */
    private static final int MAX_YEAR_WIDTH = 10;
    private static final int CENTURY = 100;
    private static final int NANOS_IN_MILLI = 1_000_000;
    private static final long MILLIS_IN_SECOND = 1000;
    /**
     * The first year whose every date {@link Date} and {@code java.time} show alike. They differ before it: the old
     * calendar ended in 1582, and up to the start of 1900 {@link Date} takes the standard time of a zone where
     * {@code java.time} takes the local mean time of its city, minutes away.
     */
    private static final int FIRST_YEAR_OF_TODAY = 1901;
    /** The start of that year. An earlier date shows the day and the time of the day that {@link Date} does. */
    private static final long CALENDAR_OF_TODAY = LocalDate.of(FIRST_YEAR_OF_TODAY, 1, 1)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli();
    /** A year of two digits falls within this many years before the current date. */
    private static final int YEARS_BACK = 80;
    private static final LocalDate SHORT_YEAR_BASE = LocalDate.of(2000, 1, 1);
    /**
     * The century a year of two digits is read into at first, to tell it from a year as written. It is 8000 years
     * after the base, so its years have the same leap days and the same days of the week.
     */
    private static final int READ_CENTURY = 10_000;
    private static final LocalDate READ_BASE = LocalDate.of(READ_CENTURY, 1, 1);

    @EqualsAndHashCode.Include
    private final String text;
    @Getter(AccessLevel.PACKAGE)
    private final boolean blank;
    private final DateTimeFormatter printer;
    /** Reads every year as written. */
    private final DateTimeFormatter parser;
    /**
     * Reads a year of two digits into the century of {@link #READ_CENTURY} and a longer one as written, or
     * {@code null} when the pattern has no year of one or two letters.
     */
    private final @Nullable DateTimeFormatter shortYearParser;
    /** The year a year of two digits is read into, or {@code null} when the pattern has no such year. */
    private final @Nullable TemporalField shortYear;
    /**
     * Reads every year as written and leaves the day of the week unchecked, or {@code null} when the pattern reads
     * no day of the week next to a whole date. The day is then checked in the calendar of the date.
     */
    private final @Nullable DateTimeFormatter anyDayOfWeekParser;
    /** The letters of the pattern that a calendar completes to a date when the pattern reads no whole date. */
    private final String completedByCalendar;
    /** Reads the text before the name of a zone, or {@code null} when the pattern reads no such name. */
    private final @Nullable DateTimeFormatter beforeZone;

    /**
     * Parses a pattern of a date.
     *
     * @throws IllegalArgumentException when the pattern is not valid, with the reason as its message
     */
    public static DatePattern of(String text) {
        var blank = text.isBlank();
        var tokens = tokens(blank ? DEFAULT : text);
        var era = tokens.stream().anyMatch(token -> token.letter() == 'G');
        TemporalField shortYear = null;
        for (var token : tokens) {
            if (shortYear == null && token.isShortYear()) {
                shortYear = yearOf(token.letter(), era);
            }
        }
        var parser = formatter(tokens, Mode.READ, era);
        var shortYearParser = shortYear == null ? null : formatter(tokens, Mode.READ_SHORT_YEAR, era);
        // The days of the week differ from century to century and from the old calendar to the one of today
        var dayOfWeekLater = has(tokens, DAYS_OF_WEEK) && has(tokens, DAYS) && !has(tokens, WEEKS);
        if (dayOfWeekLater && shortYearParser != null) {
            shortYearParser = shortYearParser.withResolverFields(ALL_BUT_DAY_OF_WEEK);
        }
        var zone = indexOf(tokens, "z");
        return new DatePattern(text,
                blank,
                formatter(tokens, Mode.PRINT, era),
                parser,
                shortYearParser,
                shortYear,
                dayOfWeekLater ? parser.withResolverFields(ALL_BUT_DAY_OF_WEEK) : null,
                letters(tokens, COMPLETED_BY_CALENDAR),
                zone < 0 ? null : formatter(tokens.subList(0, zone), Mode.READ, era));
    }

    private static boolean has(List<Token> tokens, String letters) {
        return indexOf(tokens, letters) >= 0;
    }

    /** The place of the first run of one of the letters, or -1. */
    private static int indexOf(List<Token> tokens, String letters) {
        for (var i = 0; i < tokens.size(); i++) {
            if (letters.indexOf(tokens.get(i).letter()) >= 0) {
                return i;
            }
        }
        return -1;
    }

    /** Those of the letters that the pattern has. */
    private static String letters(List<Token> tokens, String letters) {
        var found = new StringBuilder();
        for (var token : tokens) {
            if (letters.indexOf(token.letter()) >= 0) {
                found.append(token.letter());
            }
        }
        return found.toString();
    }

    private static Set<TemporalField> allButDayOfWeek() {
        var fields = new HashSet<TemporalField>(EnumSet.complementOf(EnumSet.of(ChronoField.DAY_OF_WEEK)));
        fields.addAll(List.of(WEEK.weekBasedYear(), WEEK.weekOfWeekBasedYear(), WEEK.weekOfMonth()));
        return Set.copyOf(fields);
    }

    /** Whether the pattern reads a year of two digits by the current date. */
    boolean isShortYear() {
        return shortYear != null;
    }

    /**
     * The date written by the pattern, in the time zone of the server. A date before the year 1901 shows the day
     * and the time of the day that {@link Date} does: the day of the calendar of that time before 1583, and the
     * standard time of the zone, not the local mean time of its city.
     */
    String format(Date date) {
        var time = date.getTime();
        return printer.format(time >= CALENDAR_OF_TODAY ? Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
                : new OldDate(date));
    }

    /**
     * The moment of a date and a time of the day before the year 1901, as {@link Date} counts it: by the calendar of
     * that time before 1583, and at the standard time of the zone.
     *
     * @param dayOfWeek the day of the week the date must fall on, from 1 for Monday, or 0 for any
     * @return the moment, or {@code null} when the date is no day of that calendar or falls on another day of the
     *         week
     */
    private static @Nullable Date oldDateOf(LocalDateTime moment, TimeZone zone, int dayOfWeek) {
        var calendar = strictCalendar(zone);
        setYear(calendar, moment.getYear());
        calendar.set(Calendar.MONTH, moment.getMonthValue() - 1);
        calendar.set(Calendar.DAY_OF_MONTH, moment.getDayOfMonth());
        calendar.set(Calendar.HOUR_OF_DAY, moment.getHour());
        calendar.set(Calendar.MINUTE, moment.getMinute());
        calendar.set(Calendar.SECOND, moment.getSecond());
        calendar.set(Calendar.MILLISECOND, moment.getNano() / NANOS_IN_MILLI);
        if (dayOfWeek > 0) {
            calendar.set(Calendar.DAY_OF_WEEK, dayOfWeek % 7 + 1);
        }
        try {
            return calendar.getTime();
        } catch (IllegalArgumentException e) {
            // As one of the ten days of October 1582 that the change of the calendar skipped
            return null;
        }
    }

    /** The moment of the date and the time of the day at the offset, or {@code null} when no {@link Date} holds it. */
    private static @Nullable Date dateOf(LocalDateTime moment, ZoneOffset offset) {
        try {
            var millis = Math.multiplyExact(moment.toEpochSecond(offset), MILLIS_IN_SECOND);
            return new Date(Math.addExact(millis, moment.getNano() / NANOS_IN_MILLI));
        } catch (ArithmeticException e) {
            return null;
        }
    }

    /**
     * The offset of a zone at a local time. A time that the clocks skip is moved forward by the length of the skip,
     * and a time that the clocks repeat is the later one.
     */
    private static ZoneOffset offsetOf(ZoneRules rules, LocalDateTime moment) {
        var offsets = rules.getValidOffsets(moment);
        return offsets.isEmpty() ? rules.getTransition(moment).getOffsetBefore() : offsets.getLast();
    }

    /**
     * The offset the text gives a local time. An offset written as a number is taken as it is. The name of the
     * standard time of a zone, or of its daylight saving time, gives the offset of that time whatever the date is.
     * A name that several zones share is the one of the time zone of the server, when it is among them.
     */
    private ZoneOffset offsetOf(TemporalAccessor read, ZoneId zone, LocalDateTime moment, String str) {
        var written = read.query(TemporalQueries.offset());
        if (written != null || beforeZone == null) {
            return written != null ? written : offsetOf(zone.getRules(), moment);
        }
        var name = new ParsePosition(0);
        beforeZone.parseUnresolved(str, name);
        var timeZone = TimeZone.getDefault();
        var standardName = nameLength(str, name.getIndex(), timeZone, false);
        var daylightName = nameLength(str, name.getIndex(), timeZone, true);
        if (standardName == 0 && daylightName == 0) {
            timeZone = TimeZone.getTimeZone(zone);
            standardName = nameLength(str, name.getIndex(), timeZone, false);
            daylightName = nameLength(str, name.getIndex(), timeZone, true);
        }
        var rules = timeZone.toZoneId().getRules();
        var offset = offsetOf(rules, moment);
        var saving = timeZone.getDSTSavings() / (int) MILLIS_IN_SECOND;
        if (standardName == daylightName || saving == 0) {
            // The identifier of the zone, or a name it has for both times: the zone tells the time by the date
            return offset;
        }
        var standard = rules.getStandardOffset(moment.toInstant(offset));
        return standardName > daylightName ? standard : ZoneOffset.ofTotalSeconds(standard.getTotalSeconds() + saving);
    }

    /** The length of the name of the standard or of the daylight saving time of the zone at the place, or 0. */
    private static int nameLength(String str, int start, TimeZone zone, boolean daylight) {
        var fullName = zone.getDisplayName(daylight, TimeZone.LONG, Locale.US);
        if (str.regionMatches(true, start, fullName, 0, fullName.length())) {
            return fullName.length();
        }
        var shortName = zone.getDisplayName(daylight, TimeZone.SHORT, Locale.US);
        return str.regionMatches(true, start, shortName, 0, shortName.length()) ? shortName.length() : 0;
    }

    /** A calendar of the US weeks with no field set, which takes no value a date does not have. */
    private static GregorianCalendar strictCalendar(TimeZone zone) {
        var calendar = new GregorianCalendar(zone, Locale.US);
        calendar.setLenient(false);
        calendar.clear();
        return calendar;
    }

    /** Sets a year counted through zero: the year 0 is the year 1 BC. */
    private static void setYear(Calendar calendar, int year) {
        calendar.set(Calendar.ERA, year > 0 ? GregorianCalendar.AD : GregorianCalendar.BC);
        calendar.set(Calendar.YEAR, year > 0 ? year : 1 - year);
    }

    /** The year of a calendar counted through zero. */
    private static int yearOf(Calendar calendar) {
        var year = calendar.get(Calendar.YEAR);
        return calendar.get(Calendar.ERA) == GregorianCalendar.BC ? 1 - year : year;
    }

    /**
     * Reads a date strictly. A local time that a change of the clocks skips is moved forward by the length of the
     * skip.
     *
     * @return the date, or {@code null} when the whole text is not a date of the pattern
     */
    @Nullable Date parse(String str) {
        var read = shortYearParser == null ? null : read(str, shortYearParser);
        var moment = read == null ? null : inCentury(read);
        // A day of the week next to a year of two digits is checked in the century of the year
        var anyDayOfWeek = moment != null;
        if (moment == null) {
            read = read(str, parser);
            if (read == null && anyDayOfWeekParser != null) {
                // The day of the week may be the one of the old calendar
                read = read(str, anyDayOfWeekParser);
                anyDayOfWeek = true;
            }
            moment = read == null ? null : momentOf(read);
        }
        return moment == null ? null : dateOf(read, moment, str, anyDayOfWeek);
    }

    /**
     * The moment of the date and the time of the day that were read, in the zone that was read or in the time zone
     * of the server.
     *
     * @param anyDayOfWeek whether the day of the week of the text is still to be checked
     * @return the moment, or {@code null} for a date that falls on another day of the week, a day the calendar of
     *         that time skipped or a moment no {@link Date} holds
     */
    private @Nullable Date dateOf(TemporalAccessor read, LocalDateTime moment, String str, boolean anyDayOfWeek) {
        var zone = read.query(TemporalQueries.zone());
        var old = moment.getYear() < FIRST_YEAR_OF_TODAY;
        var dayOfWeek = anyDayOfWeekParser != null && (anyDayOfWeek || old) ? dayOfWeek(str) : 0;
        if (old) {
            var offset = read.query(TemporalQueries.offset());
            var readZone = offset == null ? zone : offset;
            var timeZone = readZone == null ? TimeZone.getDefault() : TimeZone.getTimeZone(readZone);
            return oldDateOf(moment, timeZone, dayOfWeek);
        }
        if (dayOfWeek > 0 && dayOfWeek != moment.getDayOfWeek().getValue()) {
            return null;
        }
        return dateOf(moment,
                zone == null ? offsetOf(ZoneId.systemDefault().getRules(), moment) : offsetOf(read, zone, moment, str));
    }

    /** The day of the week the text gives the date, from 1 for Monday. */
    private int dayOfWeek(String str) {
        var fields = anyDayOfWeekParser.parseUnresolved(str, new ParsePosition(0));
        return Math.toIntExact(fields.getLong(ChronoField.DAY_OF_WEEK));
    }

    private static @Nullable TemporalAccessor read(String str, DateTimeFormatter formatter) {
        var position = new ParsePosition(0);
        // No date is read from a text of another form, or of the form of the pattern that is no date, as February 30
        var read = (TemporalAccessor) formatter.toFormat().parseObject(str, position);
        return read != null && position.getIndex() == str.length() ? read : null;
    }

    /** The moment that was read, a year of two digits moved into the century around the current date. */
    private @Nullable LocalDateTime inCentury(TemporalAccessor read) {
        var moment = momentOf(read);
        if (moment == null || shortYear == null) {
            return null;
        }
        var date = moment.toLocalDate();
        var readYear = date.get(shortYear);
        if (readYear < READ_CENTURY || readYear >= READ_CENTURY + CENTURY) {
            // A year of more digits is read as written
            return moment;
        }
        var start = LocalDateTime.now().minusYears(YEARS_BACK);
        var startYear = start.getLong(shortYear);
        var year = startYear - startYear % CENTURY + readYear % CENTURY;
        var moved = date.with(shortYear, year < startYear ? year + CENTURY : year);
        if (moved.atTime(moment.toLocalTime()).isBefore(start)) {
            moved = date.with(shortYear, moved.getLong(shortYear) + CENTURY);
        }
        // February 29 or the week 53 of a year that has none is no date
        var kept = shortYear instanceof ChronoField ? ChronoField.DAY_OF_MONTH : WEEK.weekOfWeekBasedYear();
        return moved.get(kept) == date.get(kept) ? moved.atTime(moment.toLocalTime()) : null;
    }

    /** The date and the time that were read. What the pattern does not read is the start of 1970, of a day. */
    private @Nullable LocalDateTime momentOf(TemporalAccessor read) {
        try {
            var date = read.query(TemporalQueries.localDate());
            if (date == null) {
                date = completedByCalendar.isEmpty()
                        ? LocalDate.of(get(read, ChronoField.YEAR, 1970),
                                get(read, ChronoField.MONTH_OF_YEAR, 1),
                                get(read, ChronoField.DAY_OF_MONTH, 1))
                        : completed(read);
            }
            var time = read.query(TemporalQueries.localTime());
            if (time == null) {
                time = LocalTime.of(hourOf(read),
                        get(read, ChronoField.MINUTE_OF_HOUR, 0),
                        get(read, ChronoField.SECOND_OF_MINUTE, 0),
                        get(read, ChronoField.MILLI_OF_SECOND, 0) * NANOS_IN_MILLI);
            }
            return LocalDateTime.of(date, time);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int hourOf(TemporalAccessor read) {
        if (read.isSupported(ChronoField.HOUR_OF_DAY)) {
            return read.get(ChronoField.HOUR_OF_DAY);
        }
        return read.isSupported(ChronoField.CLOCK_HOUR_OF_DAY) ? read.get(ChronoField.CLOCK_HOUR_OF_DAY) % 24
                : hourOfHalfDay(read) + 12 * get(read, ChronoField.AMPM_OF_DAY, 0);
    }

    private static int hourOfHalfDay(TemporalAccessor read) {
        return read.isSupported(ChronoField.HOUR_OF_AMPM) ? read.get(ChronoField.HOUR_OF_AMPM)
                : get(read, ChronoField.CLOCK_HOUR_OF_AMPM, 0) % 12;
    }

    /**
     * The date of what was read without a whole date, as a calendar completes it: the first day of the week, of the
     * month or of the year that was read.
     *
     * @throws IllegalArgumentException when the values that were read are no date
     */
    private LocalDate completed(TemporalAccessor read) {
        var calendar = strictCalendar(TimeZone.getTimeZone(ZoneOffset.UTC));
        if (read.isSupported(ChronoField.YEAR)) {
            setYear(calendar, read.get(ChronoField.YEAR));
        }
        set(calendar, Calendar.MONTH, read, ChronoField.MONTH_OF_YEAR, -1);
        set(calendar, Calendar.DAY_OF_MONTH, read, ChronoField.DAY_OF_MONTH, 0);
        set(calendar, Calendar.DAY_OF_YEAR, read, ChronoField.DAY_OF_YEAR, 0);
        set(calendar, Calendar.DAY_OF_WEEK_IN_MONTH, read, ChronoField.ALIGNED_WEEK_OF_MONTH, 0);
        // The calendar counts the days of a week from Sunday, and a date from Monday
        var dayOfWeek = read.isSupported(ChronoField.DAY_OF_WEEK) ? read.get(ChronoField.DAY_OF_WEEK) % 7 + 1
                : Calendar.SUNDAY;
        if (read.isSupported(ChronoField.DAY_OF_WEEK)) {
            calendar.set(Calendar.DAY_OF_WEEK, dayOfWeek);
        }
        if (reads('W')) {
            calendar.set(Calendar.WEEK_OF_MONTH, week(read, WEEK.weekOfMonth()));
        }
        if (reads('Y')) {
            var week = reads('w') ? week(read, WEEK.weekOfWeekBasedYear()) : 1;
            calendar.setWeekDate(week(read, WEEK.weekBasedYear()), week, dayOfWeek);
        } else if (reads('w')) {
            calendar.set(Calendar.WEEK_OF_YEAR, week(read, WEEK.weekOfWeekBasedYear()));
        }
        return LocalDate.of(yearOf(calendar), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH));
    }

    private boolean reads(char letter) {
        return completedByCalendar.indexOf(letter) >= 0;
    }

    private static int week(TemporalAccessor read, TemporalField field) {
        return Math.toIntExact(read.getLong(field));
    }

    private static void set(Calendar calendar, int calendarField, TemporalAccessor read, ChronoField field, int shift) {
        if (read.isSupported(field)) {
            calendar.set(calendarField, read.get(field) + shift);
        }
    }

    private static int get(TemporalAccessor read, ChronoField field, int absent) {
        return read.isSupported(field) ? read.get(field) : absent;
    }

    /** The letters of the pattern in runs of one letter, and the texts between them. */
    private static List<Token> tokens(String pattern) {
        var tokens = new ArrayList<Token>();
        var literal = new StringBuilder();
        var quoted = false;
        var i = 0;
        while (i < pattern.length()) {
            var c = pattern.charAt(i);
            var next = i + 1;
            if (c == '\'') {
                if (next < pattern.length() && pattern.charAt(next) == '\'') {
                    literal.append(c);
                    next++;
                } else {
                    quoted = !quoted;
                }
            } else if (quoted || !isLetter(c)) {
                literal.append(c);
            } else {
                while (next < pattern.length() && pattern.charAt(next) == c) {
                    next++;
                }
                flush(literal, tokens);
                tokens.add(new Token(c, next - i, ""));
            }
            i = next;
        }
        if (quoted) {
            throw new IllegalArgumentException("Unterminated quote");
        }
        flush(literal, tokens);
        return tokens;
    }

    private static boolean isLetter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static void flush(StringBuilder literal, List<Token> tokens) {
        if (!literal.isEmpty()) {
            tokens.add(new Token('\'', 0, literal.toString()));
            literal.setLength(0);
        }
    }

    private static DateTimeFormatter formatter(List<Token> tokens, Mode mode, boolean era) {
        var builder = new DateTimeFormatterBuilder();
        for (var i = 0; i < tokens.size(); i++) {
            var token = tokens.get(i);
            // A number followed by a number has no separator: it takes the digits its letters count
            var fixed = mode != Mode.PRINT && i + 1 < tokens.size() && tokens.get(i + 1).isNumber();
            append(builder, token, mode, fixed, era);
        }
        var formatter = builder.toFormatter(Locale.US).withChronology(IsoChronology.INSTANCE);
        return mode == Mode.PRINT ? formatter : formatter.withResolverStyle(ResolverStyle.STRICT);
    }

    private static void append(DateTimeFormatterBuilder builder, Token token, Mode mode, boolean fixed, boolean era) {
        var count = token.count();
        switch (token.letter()) {
            case '\'' -> builder.appendLiteral(token.literal());
            case 'G' -> text(builder, ChronoField.ERA, TextStyle.SHORT);
            case 'y', 'Y' -> year(builder, token, mode, fixed, yearOf(token.letter(), era));
            case 'M', 'L' -> {
                if (count <= 2) {
                    number(builder, ChronoField.MONTH_OF_YEAR, count, mode, fixed);
                } else {
                    text(builder, ChronoField.MONTH_OF_YEAR, count >= 4 ? TextStyle.FULL : TextStyle.SHORT);
                }
            }
            case 'E' -> text(builder, ChronoField.DAY_OF_WEEK, count >= 4 ? TextStyle.FULL : TextStyle.SHORT);
            case 'a' -> text(builder, ChronoField.AMPM_OF_DAY, TextStyle.SHORT);
            case 'z' -> builder.parseCaseInsensitive()
                    .appendZoneText(count >= 4 ? TextStyle.FULL : TextStyle.SHORT)
                    .parseCaseSensitive();
            case 'Z' -> builder.appendOffset("+HHMM", "+0000");
            case 'X' -> builder.appendOffset(isoOffset(count), "Z");
            default -> number(builder, numberOf(token.letter()), count, mode, fixed);
        }
    }

    private static String isoOffset(int count) {
        return switch (count) {
            case 1 -> "+HH";
            case 2 -> "+HHMM";
            case 3 -> "+HH:MM";
            default -> throw new IllegalArgumentException("invalid ISO 8601 format: length=" + count);
        };
    }

    private static TemporalField yearOf(char letter, boolean era) {
        if (letter == 'Y') {
            return WEEK.weekBasedYear();
        }
        return era ? ChronoField.YEAR_OF_ERA : ChronoField.YEAR;
    }

    private static TemporalField numberOf(char letter) {
        return switch (letter) {
            case 'w' -> WEEK.weekOfWeekBasedYear();
            case 'W' -> WEEK.weekOfMonth();
            case 'D' -> ChronoField.DAY_OF_YEAR;
            case 'd' -> ChronoField.DAY_OF_MONTH;
            case 'F' -> ChronoField.ALIGNED_WEEK_OF_MONTH;
            case 'u' -> ChronoField.DAY_OF_WEEK;
            case 'H' -> ChronoField.HOUR_OF_DAY;
            case 'k' -> ChronoField.CLOCK_HOUR_OF_DAY;
            case 'K' -> ChronoField.HOUR_OF_AMPM;
            case 'h' -> ChronoField.CLOCK_HOUR_OF_AMPM;
            case 'm' -> ChronoField.MINUTE_OF_HOUR;
            case 's' -> ChronoField.SECOND_OF_MINUTE;
            case 'S' -> ChronoField.MILLI_OF_SECOND;
            default -> throw new IllegalArgumentException("Illegal pattern character '" + letter + "'");
        };
    }

    private static void year(DateTimeFormatterBuilder builder,
                             Token token,
                             Mode mode,
                             boolean fixed,
                             TemporalField field) {
        if (mode == Mode.PRINT && token.count() == 2) {
            builder.appendValueReduced(field, 2, 2, SHORT_YEAR_BASE);
        } else if (mode == Mode.READ_SHORT_YEAR && token.isShortYear()) {
            builder.appendValueReduced(field, 2, fixed ? 2 : MAX_YEAR_WIDTH, READ_BASE);
        } else {
            number(builder, field, token.count(), mode, fixed);
        }
    }

    private static void number(DateTimeFormatterBuilder builder,
                               TemporalField field,
                               int count,
                               Mode mode,
                               boolean fixed) {
        var width = Math.min(count, MAX_WIDTH);
        if (mode == Mode.PRINT) {
            builder.appendValue(field, width, MAX_WIDTH, SignStyle.NORMAL);
        } else if (fixed) {
            builder.appendValue(field, width);
        } else {
            builder.appendValue(field, 1, MAX_WIDTH, SignStyle.NOT_NEGATIVE);
        }
    }

    /** A name, written in the given style and read in any style and in any case. */
    private static void text(DateTimeFormatterBuilder builder, TemporalField field, TextStyle style) {
        builder.parseCaseInsensitive().parseLenient().appendText(field, style).parseStrict().parseCaseSensitive();
    }

    /** The pattern as it is written. */
    @Override
    public String toString() {
        return text;
    }

    /**
     * A date before the year 1901 as {@link Date} shows it: its day, its day of the week and its weeks by the
     * calendar of that time, and its time of the day at the standard time of the zone.
     */
    private record OldDate(GregorianCalendar calendar) implements TemporalAccessor {

        OldDate(Date date) {
            this(new GregorianCalendar(TimeZone.getDefault(), Locale.US));
            calendar.setTime(date);
        }

        @Override
        public boolean isSupported(TemporalField field) {
            return true;
        }

        @Override
        public long getLong(TemporalField field) {
            if (field == WEEK.weekBasedYear()) {
                return calendar.getWeekYear();
            }
            if (field == WEEK.weekOfWeekBasedYear()) {
                return calendar.get(Calendar.WEEK_OF_YEAR);
            }
            if (field == WEEK.weekOfMonth()) {
                return calendar.get(Calendar.WEEK_OF_MONTH);
            }
            if (!(field instanceof ChronoField chronoField)) {
                throw new UnsupportedTemporalTypeException("Unsupported field: " + field);
            }
            return switch (chronoField) {
                case ERA -> calendar.get(Calendar.ERA);
                // A year before our era is written without its era as it is with it
                case YEAR, YEAR_OF_ERA -> calendar.get(Calendar.YEAR);
                case MONTH_OF_YEAR -> calendar.get(Calendar.MONTH) + 1;
                case DAY_OF_MONTH -> calendar.get(Calendar.DAY_OF_MONTH);
                case DAY_OF_YEAR -> calendar.get(Calendar.DAY_OF_YEAR);
                case ALIGNED_WEEK_OF_MONTH -> calendar.get(Calendar.DAY_OF_WEEK_IN_MONTH);
                // The calendar counts the days of a week from Sunday, and a date from Monday
                case DAY_OF_WEEK -> (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
                case AMPM_OF_DAY -> calendar.get(Calendar.AM_PM);
                case HOUR_OF_DAY -> calendar.get(Calendar.HOUR_OF_DAY);
                case CLOCK_HOUR_OF_DAY -> (calendar.get(Calendar.HOUR_OF_DAY) + 23) % 24 + 1;
                case HOUR_OF_AMPM -> calendar.get(Calendar.HOUR);
                case CLOCK_HOUR_OF_AMPM -> (calendar.get(Calendar.HOUR) + 11) % 12 + 1;
                case MINUTE_OF_HOUR -> calendar.get(Calendar.MINUTE);
                case SECOND_OF_MINUTE -> calendar.get(Calendar.SECOND);
                case MILLI_OF_SECOND -> calendar.get(Calendar.MILLISECOND);
                case NANO_OF_SECOND -> calendar.get(Calendar.MILLISECOND) * NANOS_IN_MILLI;
                case INSTANT_SECONDS -> Math.floorDiv(calendar.getTimeInMillis(), MILLIS_IN_SECOND);
                case OFFSET_SECONDS -> (calendar.get(Calendar.ZONE_OFFSET) + calendar.get(Calendar.DST_OFFSET))
                        / MILLIS_IN_SECOND;
                default -> throw new UnsupportedTemporalTypeException("Unsupported field: " + field);
            };
        }

        @Override
        @SuppressWarnings("unchecked")
        public <R> R query(TemporalQuery<R> query) {
            if (query == TemporalQueries.chronology()) {
                return (R) IsoChronology.INSTANCE;
            }
            if (query == TemporalQueries.zoneId()) {
                return (R) calendar.getTimeZone().toZoneId();
            }
            return TemporalAccessor.super.query(query);
        }
    }

    private enum Mode {
        PRINT,
        READ,
        READ_SHORT_YEAR
    }

    /** A run of one letter of the pattern, or a text between the letters, whose letter is a quote. */
    private record Token(char letter, int count, String literal) {

        boolean isNumber() {
            return NUMBERS.indexOf(letter) >= 0 || (letter == 'M' || letter == 'L') && count <= 2;
        }

        boolean isShortYear() {
            return (letter == 'y' || letter == 'Y') && count <= 2;
        }
    }
}
