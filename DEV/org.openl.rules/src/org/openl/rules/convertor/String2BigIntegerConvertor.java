package org.openl.rules.convertor;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.DecimalFormat;

class String2BigIntegerConvertor extends String2NumberConverter<BigInteger> {

    @Override
    BigInteger convert(Number number, String data) {
        // NaN and infinities are parsed as Double
        if (!(number instanceof BigDecimal decimal)) {
            throw notANumber(data);
        }
        return decimal.toBigIntegerExact();
    }

    @Override
    DecimalFormat getFormatter(String format) {
        var formatter = super.getFormatter(format);
        formatter.setParseIntegerOnly(true);
        formatter.setParseBigDecimal(true);
        return formatter;
    }
}
