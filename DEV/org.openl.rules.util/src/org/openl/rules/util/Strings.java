package org.openl.rules.util;

import java.lang.reflect.Array;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.Pure;

/**
 * A set of util methods to work with strings.
 * <p>
 * Note: For OpenL rules only! Don't use it in Java code.
 *
 * @author Yury Molchan
 */
@Pure
public final class Strings {

    private Strings() {
        // Utility class
    }

    /**
     * <p>
     * Checks if String contains a search String, handling <code>null</code>. This method uses
     * {@link String#indexOf(String)}.
     * </p>
     * <p/>
     * <p>
     * A <code>null</code> String will return <code>false</code>.
     * </p>
     * <p/>
     *
     * <pre>
     * contains(null, *)     = false
     * contains(*, null)     = false
     * contains("", "")      = true
     * contains("abc", "")   = true
     * contains("abc", "a")  = true
     * contains("abc", "z")  = false
     * </pre>
     *
     * @param str       the String to check, may be null
     * @param searchStr the String to find, may be null
     * @return true if the String contains the search String, false if not or <code>null</code> string input
     */
    public static boolean contains(String str, String searchStr) {
        return str != null && searchStr != null && str.contains(searchStr);
    }

    /**
     * <p>
     * Checks if String contains a search character, handling <code>null</code>. This method uses
     * {@link String#indexOf(int)}.
     * </p>
     * <p/>
     * <p>
     * A <code>null</code> or empty ("") String will return <code>false</code>.
     * </p>
     * <p/>
     *
     * <pre>
     * contains(null, *)    = false
     * contains("", *)      = false
     * contains("abc", 'a') = true
     * contains("abc", 'z') = false
     * </pre>
     *
     * @param str        the String to check, may be null
     * @param searchChar the character to find
     * @return true if the String contains the search character, false if not or <code>null</code> string input
     */
    public static boolean contains(String str, char searchChar) {
        return !isEmpty0(str) && str.indexOf(searchChar) != -1;
    }

    /**
     * <p>
     * Checks if the String contains any character in the given set of characters.
     * </p>
     * <p/>
     * <p>
     * A <code>null</code> String will return <code>false</code>. A <code>null</code> or zero length search array will
     * return <code>false</code>.
     * </p>
     * <p/>
     *
     * <pre>
     * containsAny(null, *)                = false
     * containsAny("", *)                  = false
     * containsAny(*, null)                = false
     * containsAny(*, [])                  = false
     * containsAny("zzabyycdxx",['z','a']) = true
     * containsAny("zzabyycdxx",['b','y']) = true
     * containsAny("aba", ['z'])           = false
     * </pre>
     *
     * @param str   the String to check, may be null
     * @param chars the chars to search for, may be null
     * @return the <code>true</code> if any of the chars are found, <code>false</code> if no match or null input
     */
    public static boolean containsAny(String str, char... chars) {
        if (isEmpty0(str) || chars == null) {
            return false;
        }
        for (char ch : chars) {
            if (str.indexOf(ch) != -1) {
                return true;
            }
        }
        return false;
    }

    /**
     * <p>
     * Checks if the String contains any character in the given set of characters.
     * </p>
     * <p/>
     * <p>
     * A <code>null</code> String will return <code>false</code>. A <code>null</code> search string will return
     * <code>false</code>.
     * </p>
     * <p/>
     *
     * <pre>
     * containsAny(null, *)            = false
     * containsAny("", *)              = false
     * containsAny(*, null)            = false
     * containsAny(*, "")              = false
     * containsAny("zzabyycdxx", "za") = true
     * containsAny("zzabyycdxx", "by") = true
     * containsAny("aba","z")          = false
     * </pre>
     *
     * @param str         the String to check, may be null
     * @param searchChars the chars to search for, may be null
     * @return the <code>true</code> if any of the chars are found, <code>false</code> if no match or null input
     */
    public static boolean containsAny(String str, String searchChars) {
        return !isEmpty0(str) && !isEmpty0(searchChars) && containsAny(str, searchChars.toCharArray());
    }

    /**
     * Checks if a String is empty ("") or null or blank (" ").<br />
     * <br />
     * <code>
     * isEmpty(null)      = true <br />
     * isEmpty("")        = true <br />
     * isEmpty(" ")       = true <br />
     * isEmpty("bob")     = false <br />
     * isEmpty("  bob  ") = false <br />
     * </code>
     *
     * @param str the String to check, may be null
     * @return true if the String is empty or null or blank
     */
    public static boolean isEmpty(String str) {
        return str == null || str.trim().isEmpty();
    }

    /**
     * Checks if a String is NOT empty ("") or null or blank (" ").<br />
     * <br />
     * <code>
     * isNotEmpty(null)      = false <br />
     * isNotEmpty("")        = false <br />
     * isNotEmpty(" ")       = false <br />
     * isNotEmpty("bob")     = true <br />
     * isNotEmpty("  bob  ") = true <br />
     * </code>
     *
     * @param str the String to check, may be null
     * @return true if the String is NOT empty or null or blank
     * @see #isEmpty(String)
     */
    public static boolean isNotEmpty(String str) {
        return !isEmpty(str);
    }

    /**
     * Returns the length of this string.
     *
     * @return the length of the sequence of characters represented by this object, or 0 for null.
     */
    public static int length(String str) {
        return str == null ? 0 : str.length();
    }

    /**
     * Returns a string whose value is this string, with any leading and trailing whitespace removed.
     *
     * @return A string whose value is this string, with any leading and trailing white space removed, or this string if
     * it has no leading or trailing white space.
     */
    public static String trim(String str) {
        return str == null ? null : str.trim();
    }

    /**
     * Check if a String starts with a specified prefix.<br />
     * <br />
     * Two null references are considered to be equal. The comparison is case sensitive.<br />
     * <br />
     * <code>
     * startsWith(null, null)      = true <br />
     * startsWith(null, "abc")     = false <br />
     * startsWith("abcdef", null)  = false <br />
     * startsWith("abcdef", "abc") = true <br />
     * startsWith("ABCDEF", "abc") = false <br />
     * </code>
     *
     * @param str    the String to check, may be null
     * @param prefix the prefix to find, may be null
     * @return true if the String starts with the prefix, case sensitive, or both null
     */
    public static boolean startsWith(String str, String prefix) {
        if (str == null || prefix == null) {
            return str == null && prefix == null;
        }
        return str.startsWith(prefix);
    }

    /**
     * Check if a String ends with a specified suffix.<br />
     * <br />
     * Two null references are considered to be equal. The comparison is case sensitive.<br />
     * <br />
     * <code>
     * endsWith(null, null)      = true <br />
     * endsWith(null, "def")     = false <br />
     * endsWith("abcdef", null)  = false <br />
     * endsWith("abcdef", "def") = true <br />
     * endsWith("ABCDEF", "def") = false <br />
     * endsWith("ABCDEF", "cde") = false <br />
     * </code>
     *
     * @param str    the String to check, may be null
     * @param suffix the suffix to find, may be null
     * @return true if the String ends with the suffix, case sensitive, or both null
     */
    public static boolean endsWith(String str, String suffix) {
        if (str == null || suffix == null) {
            return str == null && suffix == null;
        }
        return str.endsWith(suffix);
    }

    /**
     * Gets a substring of the specified length that starts at the given zero-based position.
     *
     * <p>A negative position counts back from the end of the String, so -2 is the position of the last but one
     * character. The substring is the characters of the String among the {@code length} ones from that position:
     * the part before the beginning or beyond the end of the String is left out.
     *
     * <p>An empty String is returned when the position is beyond the end of the String. A null String returns null.
     *
     * <p><code>
     * substr("abcdef", 2, 2)  = "cd" <br />
     * substr("abcdef", 2, 10) = "cdef" <br />
     * substr("abcdef", 7, 1)  = "" <br />
     * substr("abcdef", -3, 2) = "de" <br />
     * substr("abcdef", -2, 2) = "ef" <br />
     * substr("abcdef", -2, 5) = "ef" <br />
     * substr("abcdef", -8, 3) = "a" <br />
     * </code>
     *
     * @param str    the String to get the substring from, may be null
     * @param pos    the zero-based position to start from, negative means count back from the end of the String by
     *               this many characters
     * @param length the number of characters to take
     * @return the substring, null if null String input
     */
    public static String substr(String str, int pos, int length) {
        if (str == null || pos >= 0) {
            return substring(str, pos, Math.clamp((long) pos + length, Integer.MIN_VALUE, Integer.MAX_VALUE));
        }
        // counted from the end, the piece may start before the String and may end at any side of its beginning
        long start = (long) str.length() + pos;
        var begin = (int) Math.clamp(start, 0, str.length());
        var end = (int) Math.clamp(start + length, 0, str.length());
        return begin < end ? str.substring(begin, end) : "";
    }

    /**
     * Gets a substring from the specified String<br />
     * <br />
     * A negative start position can be used to start n characters from the end of the String.<br />
     * <br />
     * A null String will return null. An empty ("") String will return "".<br />
     * <br />
     * * substring(null, *) = null <br />
     * substring("", *) = "" <br />
     * substring("abc", 0) = "abc" <br />
     * substring("abc", 2) = "c" <br />
     * substring("abc", 4) = "" <br />
     * substring("abc", -2) = "bc" <br />
     * substring("abc", -4) = "abc" <br />
     *
     * @param str        the String to get the substring from, may be null
     * @param beginIndex the position to start from, negative means count back from the end of the String by this many
     *                   characters
     * @return substring from start position, null if null String input
     */
    public static String substring(String str, int beginIndex) {
        if (str == null) {
            return null;
        }

        // handle negatives, which means last n characters
        if (beginIndex < 0) {
            beginIndex = str.length() + beginIndex; // remember start is negative
        }

        if (beginIndex < 0) {
            beginIndex = 0;
        }
        if (beginIndex > str.length()) {
            return "";
        }

        return str.substring(beginIndex);
    }

    /**
     * Gets a substring from the specified String <br />
     * <br />
     * A negative start position can be used to start/end n characters from the end of the String. <br />
     * <br />
     * The returned substring starts with the character in the start position and ends before the end position. All
     * position counting is zero-based -- i.e., to start at the beginning of the string use start = 0. Negative start
     * and end positions can be used to specify offsets relative to the end of the String. <br />
     * <br />
     * If start is not strictly to the left of end, "" is returned.<br />
     * <br />
     * <code>
     * substring(null, *, *)    = null <br />
     * substring("", * ,  *)    = ""; <br />
     * substring("abc", 0, 2)   = "ab" <br />
     * substring("abc", 2, 0)   = "" <br />
     * substring("abc", 2, 4)   = "c" <br />
     * substring("abc", 4, 6)   = "" <br />
     * substring("abc", 2, 2)   = "" <br />
     * substring("abc", -2, -1) = "b" <br />
     * substring("abc", -4, 2)  = "ab" <br />
     * </code>
     *
     * @param str        the String to get the substring from, may be null
     * @param beginIndex the position to start from, negative means count back from the end of the String by this many
     *                   characters
     * @param endIndex   the position to end at (exclusive), negative means count back from the end of the String by this
     *                   many characters
     * @return substring from start position to end positon, null if null String input
     */
    public static String substring(String str, int beginIndex, int endIndex) {
        if (str == null) {
            return null;
        }

        // handle negatives
        if (endIndex < 0) {
            endIndex = str.length() + endIndex; // remember end is negative
        }
        if (beginIndex < 0) {
            beginIndex = str.length() + beginIndex; // remember start is negative
        }

        // check length next
        if (endIndex > str.length()) {
            endIndex = str.length();
        }

        // if start is greater than end, return ""
        if (beginIndex > endIndex) {
            return "";
        }

        if (beginIndex < 0) {
            beginIndex = 0;
        }
        if (endIndex < 0) {
            endIndex = 0;
        }

        return str.substring(beginIndex, endIndex);
    }

    /**
     * Removes a substring only if it is at the begining of a source string, otherwise returns the source string. <br />
     * <br />
     * <p/>
     * A null source string will return null. An empty ("") source string will return the empty string. A null search
     * string will return the source string. <br />
     * <br />
     * <code>
     * removeStart(null, *)      = null <br />
     * removeStart("", *)        = "" <br />
     * removeStart(*, null)      = * <br />
     * removeStart("www.domain.com", "www.")   = "domain.com" <br />
     * removeStart("domain.com", "www.")       = "domain.com" <br />
     * removeStart("www.domain.com", "domain") = "www.domain.com" <br />
     * removeStart("abc", "")    = "abc" <br />
     * </code>
     *
     * @param str    the source String to search, may be null
     * @param remove the String to search for and remove, may be null
     * @return the substring with the string removed if found, null if null String input
     */
    public static String removeStart(String str, String remove) {
        if (isEmpty0(str) || isEmpty0(remove)) {
            return str;
        }
        if (str.startsWith(remove)) {
            return str.substring(remove.length());
        }
        return str;
    }

    /**
     * Removes a substring only if it is at the end of a source string, otherwise returns the source string. <br />
     * <br />
     * <p/>
     * A null source string will return null. An empty ("") source string will return the empty string. A null search
     * string will return the source string. <br />
     * <br />
     * <code>
     * removeEnd(null, *)      = null <br />
     * removeEnd("", *)        = "" <br />
     * removeEnd(*, null)      = * <br />
     * removeEnd("www.domain.com", ".com.")  = "www.domain.com" <br />
     * removeEnd("www.domain.com", ".com")   = "www.domain" <br />
     * removeEnd("www.domain.com", "domain") = "www.domain.com" <br />
     * removeEnd("abc", "")    = "abc" <br />
     * </code>
     *
     * @param str    the source String to search, may be null
     * @param remove the String to search for and remove, may be null
     * @return the String to search for and remove, may be null
     */
    public static String removeEnd(String str, String remove) {
        if (isEmpty0(str) || isEmpty0(remove)) {
            return str;
        }
        if (str.endsWith(remove)) {
            return str.substring(0, str.length() - remove.length());
        }
        return str;
    }

    /**
     * Converts a String to lower case <br />
     * <br />
     * A null input String returns null. <br />
     * <br />
     * <p/>
     * <code>
     * lowerCase(null)  = null <br />
     * lowerCase("")    = "" <br />
     * lowerCase("aBc") = "abc" <br />
     * </code>
     *
     * @param str the String to lower case, may be null
     * @return the lower cased String, null if null String input
     */
    public static String lowerCase(String str) {
        if (str == null) {
            return null;
        }
        return str.toLowerCase(Locale.ROOT);
    }

    /**
     * Converts a String to upper case <br />
     * <br />
     * A null input String returns null.<br />
     * <br />
     * <p/>
     * <code>
     * upperCase(null)  = null <br />
     * upperCase("")    = "" <br />
     * upperCase("aBc") = "ABC" <br />
     * </code>
     *
     * @param str the String to upper case, may be null
     * @return the upper cased String, null if null String input
     */
    public static String upperCase(String str) {
        if (str == null) {
            return null;
        }
        return str.toUpperCase(Locale.ROOT);
    }

    /**
     * Replaces all occurrences of a String within another String <br />
     * <br />
     * <p/>
     * A null reference passed to this method is a no-op. <br />
     * <br />
     * <p/>
     * <code>
     * replace(null, *, *)        = null <br />
     * replace("", *, *)          = "" <br />
     * replace("any", null, *)    = "any" <br />
     * replace("any", *, null)    = "any" <br />
     * replace("any", "", *)      = "any" <br />
     * replace("aba", "a", null)  = "aba" <br />
     * replace("aba", "a", "")    = "b" <br />
     * replace("aba", "a", "z")   = "zbz" <br />
     * </code>
     *
     * @param str          text to search and replace in, may be null
     * @param searchString the String to search for, may be null
     * @param replacement  the String to replace it with, may be null
     * @return the text with any replacements processed, null if null String input
     */
    public static String replace(String str, String searchString, String replacement) {
        return replace(str, searchString, replacement, -1);
    }

    /**
     * Replaces a String with another String inside a larger String, for the first max values of the search String.<br>
     * <br />
     * A null reference passed to this method is a no-op. <br />
     * <br />
     * <p/>
     * <code>
     * replace(null, *, *, *)         = null <br />
     * replace("", *, *, *)           = "" <br />
     * replace("any", null, *, *)     = "any" <br />
     * replace("any", *, null, *)     = "any"    <br />
     * replace("any", "", *, *)       = "any"    <br />
     * replace("any", *, *, 0)        = "any"    <br />
     * replace("abaa", "a", null, -1) = "abaa" <br />
     * replace("abaa", "a", "", -1)   = "b" <br />
     * replace("abaa", "a", "z", 0)   = "abaa" <br />
     * replace("abaa", "a", "z", 1)   = "zbaa" <br />
     * replace("abaa", "a", "z", 2)   = "zbza" <br />
     * replace("abaa", "a", "z", -1)  = "zbzz" <br />
     * </code>
     *
     * @param str          text to search and replace in, may be null
     * @param searchString the String to search for, may be null
     * @param replacement  the String to replace it with, may be null
     * @param max          maximum number of values to replace, or -1 if no maximum
     * @return the text with any replacements processed, null if null String input
     */
    public static String replace(String str, String searchString, String replacement, int max) {
        if (isEmpty0(str) || isEmpty0(searchString) || replacement == null || max == 0) {
            return str;
        }
        var start = 0;
        var end = str.indexOf(searchString, start);
        if (end == -1) {
            return str;
        }
        final var replLength = searchString.length();
        var increase = replacement.length() - replLength;
        increase = Math.max(increase, 0);
        increase *= max < 0 ? 16 : Math.min(max, 64);
        final var buf = new StringBuilder(str.length() + increase);
        while (end != -1) {
            buf.append(str, start, end).append(replacement);
            start = end + replLength;
            if (--max == 0) {
                break;
            }
            end = str.indexOf(searchString, start);
        }
        buf.append(str.substring(start));
        return buf.toString();
    }

    /**
     * Converts a value to a text. A number is written as {@link Numbers#toString(Number)} writes it, and a date in the
     * ISO form {@code yyyy-MM-dd}, as in {@code 2024-01-15}.
     * <p>
     * An array is written as its elements in square brackets, separated by a comma and a space, as in
     * {@code [1, 2, 3]}. An element is written as this function writes a value of its type, and an empty element as
     * {@code null}. An array inside an array is written in its own brackets, as in {@code [[1, 2], [3]]}.
     *
     * @return the text, or {@code null} for an empty value
     */
    public static String toString(Object obj) {
        return switch (obj) {
            case null -> null;
            case Number number -> Numbers.toString(number);
            case Date date -> Dates.toString(date, Dates.ISO);
            case Object array when array.getClass().isArray() -> arrayToString(array);
            case Object value -> value.toString();
        };
    }

    private static String arrayToString(Object array) {
        var length = Array.getLength(array);
        var text = new StringJoiner(", ", "[", "]");
        for (var i = 0; i < length; i++) {
            // An empty element gives null, which StringJoiner writes as "null"
            text.add(toString(element(array, i)));
        }
        return text.toString();
    }

    public static Integer toInteger(String str) {
        try {
            return isEmpty(str) ? null : Integer.parseInt(trim(str));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Double toDouble(String str) {
        try {
            return isEmpty(str) ? null : Double.parseDouble(str);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The format of {@link #toNumber}, kept for a thread: a format serves one thread at a time. */
    // Kept for the life of a thread on purpose: a format of the JDK holds no class loader of the rules
    @SuppressWarnings("java:S5164")
    private static final ThreadLocal<NumberFormat> NUMBERS = ThreadLocal
            .withInitial(() -> NumberFormat.getInstance(Locale.US));

    public static Number toNumber(String str) {
        if (isEmpty(str)) {
            return null;
        }
        var parsePosition = new ParsePosition(0);
        // DecimalFormat reads only the capital exponent letter of its symbols, and no plus sign after it
        var text = str.replace('e', 'E').replace("E+", "E");
        var parsed = NUMBERS.get().parse(text, parsePosition);
        if (parsePosition.getIndex() != text.length()) {
            return null;
        }
        return parsed;
    }

    public static boolean isNumeric(String str) {
        return toDouble(str) != null;
    }

    public static String concatenate(Object... objects) {
        if (objects == null || objects.length == 0) {
            return null;
        }
        StringBuilder builder = null;
        for (Object obj : objects) {
            if (obj != null) {
                if (builder == null) {
                    builder = new StringBuilder(16 * objects.length);
                }
                builder.append(obj);
            }
        }
        return builder == null ? null : builder.toString();
    }

    private static boolean isEmpty0(String str) {
        return str == null || str.isEmpty();
    }

    /**
     * Checks if the String is matched using given Pattern.<br/>
     * <br/>
     * Syntax:<br/>
     * <br/>
     *
     * <pre>
     * # - matches any single digit
     * ? - matches any single character
     * * - matches any character 0 or more times
     * &#64; - matches any single letter of any alphabet
     * [charlist] - matches any single character in {@code charlist}
     * [!charlist]- matches any single character not in {@code charlist}
     * X+ - matches {@code X} one or more times
     * </pre>
     * <p>
     * A {@code null} String or pattern is the same as an empty one. An empty String matches every pattern that
     * accepts no characters, such as an empty pattern or {@code *}.
     * <p>
     * <br/>
     * Examples:<br/>
     * <br/>
     * <code>
     * like(null, "")      = true<br/>
     * like(null, "*")     = true<br/>
     * like("", "#")       = false<br/>
     * like("9", "#")      = true<br/>
     * like("a", "?")      = true<br/>
     * like("a", "@")      = true<br/>
     * like("Øre", "@@@")  = true<br/>
     * like("1a23", "*")   = true<br/>
     * like("foo@bar.com", "?+\@?+\.?+")                = true<br/>
     * like("+38(099) 123-12-12", "+##(###) ###-##-##") = true<br/>
     * </code>
     *
     * @param str     any String
     * @return {@code true} if the String matches given pattern
     */
    public static boolean like(@Nullable String str, @Nullable LikePattern pattern) {
        var text = str == null ? "" : str;
        return pattern == null ? text.isEmpty() : pattern.matches(text);
    }

    /**
     * Joins an array of objects by the given delimiter to the single string. Empty strings and nulls are skipped.</br>
     * <br/>
     * An array among the objects is joined element by element, so {@code textJoin(", ", names, "Smith")} lists every
     * name and then {@code Smith}.<br/>
     * <br/>
     * Examples:<br/>
     * <br/>
     * <code>
     * textJoin(null, null)                       = null<br/>
     * textJoin(",", null)                        = null<br/>
     * textJoin(",", [])                          = ""<br/>
     * textJoin(null, ["a,b,c"])                  = "a,b,c"<br/>
     * textJoin(", ", ["a", "b", "c"])            = "a, b, c"<br/>
     * textJoin(", ", ["a", "", "b", null, "c"])  = "a, b, c"<br/>
     * textJoin(", ", ["a", "b"], "c")            = "a, b, c"<br/>
     * </code>
     *
     * @param delimiter the delimiting string
     * @param values    an array of objects to join by target delimiter
     * @return the single string computing by joining of each array element
     */
    public static String textJoin(String delimiter, Object... values) {
        if (values == null) {
            return null;
        }
        var text = new StringJoiner(isEmpty0(delimiter) ? "" : delimiter);
        join(text, values);
        return text.toString();
    }

    /** Adds the texts of the elements of an array that are not empty, of a nested array too. */
    private static void join(StringJoiner text, Object values) {
        var length = Array.getLength(values);
        for (var i = 0; i < length; i++) {
            var value = element(values, i);
            if (value != null && value.getClass().isArray()) {
                join(text, value);
            } else if (value != null) {
                var string = String.valueOf(value);
                if (!string.isEmpty()) {
                    text.add(string);
                }
            }
        }
    }

    /** The element of an array of any type. An array of objects is read directly, much faster than through reflection. */
    private static Object element(Object array, int index) {
        return array instanceof Object[] objects ? objects[index] : Array.get(array, index);
    }

    /**
     * Splits string by given delimiter.<br/>
     * <br/>
     * The string is cut at every occurrence of the whole delimiter, found from left to right. Empty parts are
     * dropped, so an empty string has no parts. Without a delimiter, a non-empty string is the only part.<br/>
     * <br/>
     * Examples:<br/>
     * <br/>
     * <code>
     * textSplit(null, null)           = null<br/>
     * textSplit(",", null)            = null<br/>
     * textSplit(",", "")              = []<br/>
     * textSplit(null, "a,b,c")        = ["a,b,c"]<br/>
     * textSplit(",", "a,b,c")         = ["a", "b", "c"]<br/>
     * textSplit(",", ",,a,,b,,c,,")   = ["a", "b", "c"]<br/>
     * textSplit(", ", "a,, b")        = ["a,", "b"]<br/>
     * </code>
     *
     * @param delimiter the delimiting string
     * @param str       string to split
     * @return the array of strings computing by splitting target string by given delimiter
     */
    public static String @Nullable [] textSplit(@Nullable String delimiter, @Nullable String str) {
        if (str == null) {
            return null;
        }
        if (delimiter == null || delimiter.isEmpty()) {
            return str.isEmpty() ? new String[0] : new String[]{str};
        }
        var parts = new ArrayList<String>();
        var start = 0;
        var end = str.indexOf(delimiter);
        while (end >= 0) {
            addToken(parts, str, start, end);
            start = end + delimiter.length();
            end = str.indexOf(delimiter, start);
        }
        addToken(parts, str, start, str.length());
        return parts.toArray(new String[0]);
    }

    private static void addToken(List<String> list, String str, int start, int end) {
        if (start < end) {
            list.add(str.substring(start, end));
        }
    }

    /**
     * Format string with given pattern and the given arguments.<br/>
     * <br/>
     * Examples:
     *
     * <pre>
     * {@code format(null) = null}
     * {@code format("")   = ""}
     * {@code format("Hello, {0}!", "John") = "Hello, John!"}
     * {@code format("{0}, {1}!", "Good evening", "John") = "Good evening, John!"}
     * </pre>
     *
     * @param args    object(s) to format
     * @return formatted string
     * @see MessageFormat
     */
    public static @Nullable String format(@Nullable MessagePattern pattern, Object... args) {
        return pattern == null ? null : pattern.format(args);
    }

    /**
     * Converts a text to a {@link Locale}.
     *
     * <p>The text is a language tag, such as {@code fr-FR}, or the same parts joined with underscores, as Java writes a
     * locale, such as {@code fr_FR}.
     *
     * @param localeStr locale as string
     * @return parsed {@link Locale} object, or {@code null} for an empty text
     */
    public static Locale toLocale(String localeStr) {
        if (isEmpty0(localeStr)) {
            return null;
        }
        return Locale.forLanguageTag(localeStr.replace('_', '-'));
    }
}
