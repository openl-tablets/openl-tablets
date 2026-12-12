package org.openl.rules.util;

import java.text.MessageFormat;
import java.util.Locale;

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

    /**
     * Parses a pattern of a message.
     *
     * @throws IllegalArgumentException when the pattern is not valid, with the reason as its message
     */
    public static MessagePattern of(String text) {
        return new MessagePattern(text, new MessageFormat(text, Locale.US));
    }

    /** The message with the arguments in the places the pattern gives them. */
    public String format(Object... args) {
        return ((MessageFormat) template.clone()).format(args);
    }

    /** The pattern as it is written. */
    @Override
    public String toString() {
        return text;
    }
}
