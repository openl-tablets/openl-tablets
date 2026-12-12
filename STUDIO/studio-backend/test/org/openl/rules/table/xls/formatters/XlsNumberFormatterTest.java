package org.openl.rules.table.xls.formatters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class XlsNumberFormatterTest {

    @ParameterizedTest
    @CsvSource(delimiterString = "->", value = {
            "1234.5 | #,##0.00 -> 1,234.50",
            "0.125 | 0.0% -> 12.5%",
            "42 | General -> 42",
            "-7.5 | 0.00;(0.00) -> (7.50)",
            "1.5 | # ?/? -> 1 1/2",
            "0.5 | # ?/? -> 1/2",
            "-0.5 | # ?/? -> -1/2",
            "0.25 | # ??/?? -> 1/4",
            "-1.75 | # ???/??? -> -1 3/4",
            "0 | # ?/? -> 0"})
    void formatsANumberAsExcelShowsIt(String valueAndFormat, String shown) {
        var parts = valueAndFormat.split(" \\| ");
        var formatter = new XlsNumberFormatter(0, parts[1], new DataFormatter(Locale.US), Locale.US);

        assertEquals(shown, formatter.format(new BigDecimal(parts[0])));
    }

    @Test
    void formatsNoValueThatIsNotANumber() {
        var formatter = new XlsNumberFormatter(0, "0.00", new DataFormatter(Locale.US), Locale.US);

        assertNull(formatter.format("12"));
        assertNull(formatter.format(null));
    }

    /**
     * The formats of many cells are made at once by many threads through one shared formatter. Their texts have the
     * same hash code, so the cache of the formatter keeps them in a tree, which concurrent changes may loop forever.
     */
    @Test
    void formatsWithOneFormatterFromManyThreads() {
        var segments = 6;
        var formats = new ArrayList<String>();
        for (var mask = 0; mask < 1 << segments; mask++) {
            var text = new StringBuilder("#,##0.00\" ");
            for (var i = 0; i < segments; i++) {
                text.append((mask >> i & 1) == 0 ? "Aa" : "BB");
            }
            formats.add(text.append('"').toString());
        }
        var threads = 16;
        assertTimeoutPreemptively(Duration.ofMinutes(1), () -> {
            for (var round = 0; round < 200; round++) {
                var shared = new DataFormatter(Locale.US);
                var formatters = formats.stream()
                        .map(format -> new XlsNumberFormatter(0, format, shared, Locale.US))
                        .toList();
                var start = new CountDownLatch(1);
                try (var pool = Executors.newFixedThreadPool(threads, Thread.ofPlatform().daemon().factory())) {
                    var results = new ArrayList<Future<?>>();
                    for (var t = 0; t < threads; t++) {
                        var first = t;
                        results.add(pool.submit(() -> {
                            start.await();
                            for (var i = 0; i < formatters.size(); i++) {
                                var index = (first + i) % formatters.size();
                                var shown = formatters.get(index).format(1234.5);
                                assertEquals("1,234.50 " + formats.get(index).substring(10, 10 + 2 * segments),
                                        shown);
                            }
                            return null;
                        }));
                    }
                    start.countDown();
                    for (var result : results) {
                        result.get();
                    }
                }
            }
        });
    }

    @Test
    void readsANumber() {
        var formatter = new XlsNumberFormatter(0, "#,##0.00", new DataFormatter(Locale.US), Locale.US);

        assertEquals(1234.5, ((Number) formatter.parse("1234.5")).doubleValue());
    }
}
