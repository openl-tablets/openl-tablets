package org.openl.rules.convertor;

import java.math.BigDecimal;
import java.text.DecimalFormat;

class String2BigDecimalConvertor extends String2NumberConverter<BigDecimal> {

    @Override
    BigDecimal convert(Number number, String data) {
        // NaN and infinities are parsed as Double
        if (!(number instanceof BigDecimal decimal)) {
            throw notANumber(data);
        }
        return decimal.stripTrailingZeros();
    }

    @Override
    DecimalFormat getFormatter(String format) {
        var formatter = super.getFormatter(format);
        // Always show .0 at the end for integer numbers
        formatter.setMinimumFractionDigits(1);
        formatter.setParseBigDecimal(true);
        return formatter;
    }
}
