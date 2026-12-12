package org.openl.rules.util;

import java.text.DateFormat;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Locale;
import java.util.TimeZone;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;

import org.openl.rules.annotations.CompiledValue;

/**
 * A pattern of {@link Strings#format(MessagePattern, Object...)}, parsed once.
 *
 * <p>The pattern is written as {@link MessageFormat} reads it: {@code Hello, {0}!}.
 *
 * @author Yury Molchan
 */
@CompiledValue("Pattern")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MessagePattern {

    @EqualsAndHashCode.Include
    private final String text;
    // Never used to format: a format of java.text is not thread-safe, so every call formats with a copy.
    private final MessageFormat template;
    /** Whether the pattern writes a date or a time. */
    private final boolean dated;

    /**
     * Parses a pattern of a message.
     *
     * @throws IllegalArgumentException when the pattern is not valid, with the reason as its message
     */
    public static MessagePattern of(String text) {
        var template = new MessageFormat(text, Locale.US);
        var dated = Arrays.stream(template.getFormats()).anyMatch(DateFormat.class::isInstance);
        return new MessagePattern(text, template, dated);
    }

    /**
     * The message with the arguments in the places the pattern gives them. A date and a time are written in the time
     * zone the server has at the call.
     */
    public String format(Object... args) {
        var format = (MessageFormat) template.clone();
        if (dated) {
            inTimeZoneOfServer(format);
        }
        return format.format(args);
    }

    /** A copy has formats of its own, and those of dates keep the time zone the pattern was parsed in. */
    private static void inTimeZoneOfServer(MessageFormat format) {
        var zone = TimeZone.getDefault();
        for (var part : format.getFormats()) {
            if (part instanceof DateFormat dates) {
                dates.setTimeZone(zone);
            }
        }
    }

    /** The pattern as it is written. */
    @Override
    public String toString() {
        return text;
    }
}
