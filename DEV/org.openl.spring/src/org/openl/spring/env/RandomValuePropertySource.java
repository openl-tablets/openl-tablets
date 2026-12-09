package org.openl.spring.env;

import java.util.Random;
import java.util.UUID;
import java.util.function.ToLongFunction;

import org.springframework.core.env.PropertySource;

import org.openl.util.StringUtils;

/**
 * Like in the Spring Boot.
 *
 * @author Yury Molchan
 */
class RandomValuePropertySource extends PropertySource<Random> {

    private static final String INT_RANGE = "random.int(";
    private static final String LONG_RANGE = "random.long(";

    public RandomValuePropertySource() {
        super("random", new Random());
    }

    private static String[] splitRange(String range) {
        var values = StringUtils.split(range, ',');
        if (values == null || values.length == 0) {
            throw new IllegalArgumentException("Illegal range '" + range + "'");
        }
        return values;
    }

    @Override
    public Object getProperty(String name) {
        switch (name) {
            case "random.int" -> { return getSource().nextInt(); }
            case "random.long" -> { return getSource().nextLong(); }
            case "random.uuid" -> { return UUID.randomUUID().toString(); }
            default -> {
                // a ranged or unknown name is resolved below
            }
        }

        if (name.startsWith(INT_RANGE)) {
            var range = parseRange(name, INT_RANGE, Integer::parseInt);
            return getSource().nextInt((int) range.min(), (int) range.max());
        }

        if (name.startsWith(LONG_RANGE)) {
            var range = parseRange(name, LONG_RANGE, Long::parseLong);
            return getSource().nextLong(range.min(), range.max());
        }
        return null;
    }

    /**
     * Reads the range of a name such as {@code random.int(10,20)}, whose lower bound is 0 when it has one bound.
     *
     * @throws IllegalArgumentException if a bound is not a number of the type, or the range is empty or negative
     */
    private static Range parseRange(String name, String prefix, ToLongFunction<String> parser) {
        var range = name.substring(prefix.length(), name.length() - 1);
        var values = splitRange(range);

        var min = 0L;
        var max = parser.applyAsLong(values[0]);
        if (values.length > 1) {
            min = max;
            max = parser.applyAsLong(values[1]);
        }

        if (min < 0 || max <= min) {
            throw new IllegalArgumentException("Illegal range '" + range + "'");
        }
        return new Range(min, max);
    }

    private record Range(long min, long max) {
    }
}
