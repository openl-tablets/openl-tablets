package org.openl.rules.convertor;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.function.LongFunction;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class String2IntegersConvertor<T extends Number> extends String2NumberConverter<T> {

    static final String2IntegersConvertor<Byte> BYTE = new String2IntegersConvertor<>(Byte.MIN_VALUE,
            Byte.MAX_VALUE,
            number -> (byte) number);
    static final String2IntegersConvertor<Short> SHORT = new String2IntegersConvertor<>(Short.MIN_VALUE,
            Short.MAX_VALUE,
            number -> (short) number);
    static final String2IntegersConvertor<Integer> INT = new String2IntegersConvertor<>(Integer.MIN_VALUE,
            Integer.MAX_VALUE,
            number -> (int) number);
    static final String2IntegersConvertor<Long> LONG = new String2IntegersConvertor<>(Long.MIN_VALUE,
            Long.MAX_VALUE,
            number -> number);

    private final long min;
    private final long max;
    private final LongFunction<T> toNumber;

    @Override
    T convert(Number number, String data) {
        // NaN and infinities are parsed as Double
        if (!(number instanceof BigDecimal decimal) || decimal.compareTo(BigDecimal.valueOf(min)) < 0
                || decimal.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new NumberFormatException(
                    "The number '%s' is out of the range [%s]".formatted(number, min + "...+" + max));
        }
        return toNumber.apply(decimal.longValue());
    }

    @Override
    DecimalFormat getFormatter(String format) {
        var formatter = super.getFormatter(format);
        formatter.setParseIntegerOnly(true);
        // Keeps the fraction of a percent value, such as 250%, so that parse() rejects it
        formatter.setParseBigDecimal(true);
        return formatter;
    }
}
