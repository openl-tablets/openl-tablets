package org.openl.info;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.StdErr;
import org.junitpioneer.jupiter.StdIo;

class OpenLLoggerTest {

    @Test
    @StdIo
    void logsTheSettingsOfABeanWithoutReadingSecretsOrCallingOtherGetters(StdErr err) {
        var dataSource = new DataSourceLike();

        new OpenLLogger() {
            @Override
            protected String getName() {
                return "test";
            }

            @Override
            protected void discover() {
                log("  {} = {}", "jdbc/db", dataSource);
            }
        }.log();

        var output = String.join("\n", err.capturedLines());
        assertTrue(output.contains("url = jdbc:h2:mem:test"), output);
        assertTrue(output.contains("password = ********"), output);
        assertFalse(output.contains("Pa$$w0rd"), output);
        assertFalse(output.contains("connection"), output);
        assertEquals(0, dataSource.connections);
        assertEquals(0, dataSource.passwordReads);
    }

    @Test
    @StdIo
    void saysMoreElementsOnlyWhenACollectionIsCut(StdErr err) {
        logValue(n -> IntStream.range(0, n).boxed().toList(), 10);
        var output = String.join("\n", err.capturedLines());
        assertTrue(output.contains("[9] = 9"), output);
        assertFalse(output.contains("More than"), output);
    }

    @Test
    @StdIo
    void cutsACollectionAfterTenElements(StdErr err) {
        logValue(n -> IntStream.range(0, n).boxed().toList(), 11);
        var output = String.join("\n", err.capturedLines());
        assertTrue(output.contains("[9] = 9"), output);
        assertFalse(output.contains("[10] = 10"), output);
        assertTrue(output.contains("More than 10 elements"), output);
    }

    @Test
    @StdIo
    void cutsAMapAfterFiftyEntries(StdErr err) {
        logValue(n -> IntStream.range(0, n).boxed().collect(Collectors.toMap(i -> "k" + i, i -> i)), 51);
        var lines = err.capturedLines();
        assertEquals(50, Arrays.stream(lines).filter(l -> l.contains("'k")).count(), String.join("\n", lines));
        assertTrue(String.join("\n", lines).contains("More than 50 elements"));
    }

    @Test
    @StdIo
    void saysMoreEntriesOnlyWhenAMapIsCut(StdErr err) {
        logValue(n -> IntStream.range(0, n).boxed().collect(Collectors.toMap(i -> "k" + i, i -> i)), 50);
        var lines = err.capturedLines();
        assertEquals(50, Arrays.stream(lines).filter(l -> l.contains("'k")).count(), String.join("\n", lines));
        assertFalse(String.join("\n", lines).contains("More than"));
    }

    @Test
    @StdIo
    void closesTheBracketsOfAnEnumValue(StdErr err) {
        logValue(n -> DayOfWeek.MONDAY, 0);
        var output = String.join("\n", err.capturedLines());
        assertTrue(output.contains("value = <java.time.DayOfWeek.MONDAY>"), output);
    }

    private static void logValue(IntFunction<Object> factory, int size) {
        var value = factory.apply(size);
        new OpenLLogger() {
            @Override
            protected String getName() {
                return "test";
            }

            @Override
            protected void discover() {
                log("  {} = {}", "value", value);
            }
        }.log();
    }

    public static final class DataSourceLike {
        private String url = "jdbc:h2:mem:test";
        private String password = "Pa$$w0rd";
        private int connections;
        private int passwordReads;

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getPassword() {
            passwordReads++;
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public Object getConnection() {
            connections++;
            return new Object();
        }
    }
}
