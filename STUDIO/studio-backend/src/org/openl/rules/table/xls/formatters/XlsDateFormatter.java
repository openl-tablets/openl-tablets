package org.openl.rules.table.xls.formatters;

import java.util.Date;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import org.openl.rules.convertor.String2DataConvertorFactory;
import org.openl.util.formatters.DateFormatter;

/**
 * Parses dates written with an Excel cell format or with the ISO representation used by the raw tables API.
 *
 * @author snshor
 */
public class XlsDateFormatter extends DateFormatter {

    private static final Pattern LOCALE_PREFIX = Pattern.compile("^\\[\\$\\-[^\\]\\n\\r\\u0085\\u2028\\u2029]*+\\]");
    private static final Pattern HOURS_THEN_MINUTES = Pattern.compile("h.MM");
    /** The marks of the 12-hour clock: AM/PM, am/pm, A/P, a/p. */
    private static final Pattern AM_PM = Pattern.compile("((AM/PM)|(A/P))", Pattern.CASE_INSENSITIVE);

    /** Rewrites an Excel date format as the pattern {@link DateFormatter} understands. */
    private static String convertToJavaFormat(String xlsFormat) {
        xlsFormat = xlsFormat.replace("m", "M");
        if (HOURS_THEN_MINUTES.matcher(xlsFormat).find()) {
            xlsFormat = HOURS_THEN_MINUTES.matcher(xlsFormat).replaceAll(
                    xlsFormat.substring(xlsFormat.lastIndexOf('h'), xlsFormat.lastIndexOf('h') + 2) + "mm");
        }
        xlsFormat = xlsFormat.replace("Y", "y");
        xlsFormat = xlsFormat.replace("\\-", "-");
        xlsFormat = xlsFormat.replace(";@", "");
        // from the description of the Excel date format:
        // If the format contains AM or PM, the hour is based on the 12-hour clock.
        // Otherwise, the hour is based on the 24-hour clock.
        if (!AM_PM.matcher(xlsFormat).find()) {
            xlsFormat = xlsFormat.replace("h", "H");
        }
        xlsFormat = AM_PM.matcher(xlsFormat).replaceAll("a");
        xlsFormat = xlsFormat.replace("\\ ", " ");
        xlsFormat = LOCALE_PREFIX.matcher(xlsFormat).replaceAll("");
        return xlsFormat;
    }

    public XlsDateFormatter(String xlsFormat) {
        super(convertToJavaFormat(xlsFormat));
    }

    @Override
    public @Nullable Object parse(String value) {
        var parsed = super.parse(value);
        if (parsed != null) {
            return parsed;
        }
        try {
            return String2DataConvertorFactory.parse(Date.class, value, null);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

}
