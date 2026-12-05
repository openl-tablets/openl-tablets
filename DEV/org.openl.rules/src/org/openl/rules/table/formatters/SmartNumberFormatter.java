package org.openl.rules.table.formatters;

import java.math.BigDecimal;
import java.util.Locale;

import lombok.RequiredArgsConstructor;

import org.openl.rules.helpers.NumberUtils;
import org.openl.util.formatters.IFormatter;
import org.openl.util.formatters.NumberFormatter;

@RequiredArgsConstructor
public class SmartNumberFormatter implements IFormatter {

    private final Locale locale;

    @Override
    public String format(Object value) {
        if (!(value instanceof Number)) {
            return null;
        }

        var number = getProcessedValue((Number) value);
        var scale = NumberUtils.getScale(number);
        var format = scale > 0 ? "#." + "#".repeat(scale) : "#";
        return new NumberFormatter(format, locale).format(number);
    }

    @Override
    public Object parse(String value) {
        throw new UnsupportedOperationException();
    }

    private static Number getProcessedValue(Number value) {
        if (value == null) {
            throw new NullPointerException("Null value is not supported");
        }

        if (value instanceof BigDecimal) {
            return value;
        }

        if (NumberUtils.isObjectFloatPointNumber(value)) {
            /**
             * Process as float point value
             */
            var d = NumberUtils.convertToDouble(value);
            var d1 = d;
            var d2 = d;
            var scale = NumberUtils.getScale(d);
            var bestScale = scale;
            var best = d;
            for (var i = 0; i < 2; i++) {
                d1 -= Math.ulp(d1);
                d2 += Math.ulp(d2);
                var s = NumberUtils.getScale(d1);
                if (s < bestScale) {
                    bestScale = s;
                    best = d1;
                }
                s = NumberUtils.getScale(d2);
                if (s < bestScale) {
                    bestScale = s;
                    best = d2;
                }
            }
            if (scale - bestScale > 1) {
                return best;
            } else {
                return d;
            }
        } else {
            return value;
        }
    }
}
