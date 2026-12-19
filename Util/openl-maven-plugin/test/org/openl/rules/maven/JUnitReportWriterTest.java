package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import org.openl.rules.testmethod.ITestUnit;
import org.openl.rules.testmethod.TestStatus;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.testmethod.result.ComparedResult;

class JUnitReportWriterTest {

    private static final Pattern TIMESTAMP = Pattern.compile(
            "timestamp=\"(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})\"");

    @TempDir
    Path dir;

    @Test
    void stampsTheSuiteWithTheLocalDateTimeInSeconds() throws Exception {
        var result = mock(TestUnitsResults.class, RETURNS_DEEP_STUBS);
        when(result.getTestUnits()).thenReturn(List.of());

        var before = LocalDateTime.now(ZoneId.systemDefault()).truncatedTo(ChronoUnit.SECONDS);
        new JUnitReportWriter(dir.toFile()).write("OpenL.Main.PremiumTest", result);
        var after = LocalDateTime.now(ZoneId.systemDefault());

        var report = Files.readString(dir.resolve("TEST-OpenL.Main.PremiumTest.xml"));
        var matcher = TIMESTAMP.matcher(report);
        assertTrue(matcher.find(), report);
        var timestamp = LocalDateTime.parse(matcher.group(1));
        assertFalse(timestamp.isBefore(before), timestamp + " is before " + before);
        assertFalse(timestamp.isAfter(after), timestamp + " is after " + after);
    }

    @Test
    void writesAnErrorWithoutAMessage() throws Exception {
        var unit = unit(TestStatus.TR_EXCEPTION);
        when(unit.getActualResult()).thenReturn(new IllegalStateException());

        var report = write(unit);

        assertTrue(report.contains("<error type=\"java.lang.IllegalStateException\">"), report);
        assertTrue(report.contains("</testsuite>"), report);
    }

    @Test
    void writesCharactersThatXmlDoesNotAllowAsTheirCodes() throws Exception {
        var error = unit(TestStatus.TR_EXCEPTION);
        when(error.getActualResult()).thenReturn(new IllegalStateException("Bad \u0000 \u001b[31mred"));
        var failure = unit(TestStatus.TR_NEQ);
        when(failure.getComparisonResults()).thenReturn(List.of(
                new ComparedResult(null, "A\u0007B", "A\uD83D\uDE00B", TestStatus.TR_NEQ)));

        var report = write(error, failure);

        var document = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new InputSource(new StringReader(report)));
        var errorElement = (Element) document.getElementsByTagName("error").item(0);
        assertEquals("Bad &#0; &#27;[31mred", errorElement.getAttribute("message"));
        assertTrue(errorElement.getTextContent().contains("Bad &#0; &#27;[31mred"), report);
        assertEquals("Expected: <A&#7;B> but was <A\uD83D\uDE00B>",
                document.getElementsByTagName("failure").item(0).getTextContent().strip());
    }

    @Test
    void writesTheElementsOfArrays() throws Exception {
        var unit = unit(TestStatus.TR_NEQ);
        when(unit.getComparisonResults()).thenReturn(List.of(
                new ComparedResult(null, new int[]{1, 2}, new int[]{1, 3}, TestStatus.TR_NEQ),
                new ComparedResult("codes", new String[]{"A"}, null, TestStatus.TR_NEQ)));

        var report = write(unit);

        assertTrue(report.contains("Expected: <[1, 2]> but was <[1, 3]>"), report);
        assertTrue(report.contains("Field codes expected: <[A]> but was <null>"), report);
    }

    @Test
    void writesLongTimesWithoutGrouping() throws Exception {
        var result = mock(TestUnitsResults.class, RETURNS_DEEP_STUBS);
        when(result.getTestUnits()).thenReturn(List.of());
        when(result.getExecutionTime()).thenReturn(1_234_567_000_000L);

        new JUnitReportWriter(dir.toFile()).write("Suite", result);

        var report = Files.readString(dir.resolve("TEST-Suite.xml"));
        var matcher = Pattern.compile("<testsuite [^>]*time=\"([^\"]+)\"").matcher(report);
        assertTrue(matcher.find(), report);
        assertEquals("1234.567", matcher.group(1));
    }

    private static ITestUnit unit(TestStatus status) {
        var unit = mock(ITestUnit.class, RETURNS_DEEP_STUBS);
        when(unit.getResultStatus()).thenReturn(status);
        when(unit.getTest().getId()).thenReturn("PremiumTest_1");
        return unit;
    }

    private String write(ITestUnit... units) throws Exception {
        var result = mock(TestUnitsResults.class, RETURNS_DEEP_STUBS);
        when(result.getTestUnits()).thenReturn(List.of(units));
        new JUnitReportWriter(dir.toFile()).write("Suite", result);
        return Files.readString(dir.resolve("TEST-Suite.xml"));
    }
}
