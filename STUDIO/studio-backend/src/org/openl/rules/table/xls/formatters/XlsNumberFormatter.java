package org.openl.rules.table.xls.formatters;

import java.util.Locale;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.DataFormatter;

import org.openl.util.formatters.IFormatter;
import org.openl.util.formatters.NumberFormatter;

/**
 * This class provides default conversion of MS Excel formats to Java formats. There is no way for practical and
 * technical reasons to map it completely 100%. Therefore this class will be supplemented by pre-defined hardcoded
 * mapping for most of embedded MS Excel formats.
 *
 * @author snshor
 */
@Slf4j
class XlsNumberFormatter implements IFormatter {


    private final int formatIndex;
    private final String format;
    private final DataFormatter dataFormatter;
    private final Locale locale;

    public XlsNumberFormatter(int xlsFormatIndex, String xlsFormat, DataFormatter xlsDataFormatter, Locale locale) {
        this.formatIndex = xlsFormatIndex;
        this.format = xlsFormat;
        this.dataFormatter = xlsDataFormatter;
        this.locale = locale;
    }

    @Override
    public String format(Object value) {
        if (!(value instanceof Number number)) {
            log.debug("Should be Number: {}", value);
            return null;
        }

        // The formatter is shared by all requests and caches the formats it makes in a map that is not thread-safe
        synchronized (dataFormatter) {
            return dataFormatter.formatRawCellContents(number.doubleValue(), formatIndex, format);
        }
    }

    @Override
    public Object parse(String value) {
        var numberFormatter = new NumberFormatter(locale);
        return numberFormatter.parse(value);
    }

}
