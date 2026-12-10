package org.openl.rules.maven;

import static org.openl.rules.testmethod.TestStatus.TR_OK;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.exception.ExceptionUtils;

import org.openl.rules.testmethod.ITestUnit;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.testmethod.result.ComparedResult;
import org.openl.types.impl.ThisField;

/**
 * Creates a xml report files compatible with surefire and JUnit formats. See
 * http://maven.apache.org/surefire/maven-surefire-plugin/xsd/surefire-test-report.xsd See
 * https://github.com/windyroad/JUnit-Schema/blob/master/JUnit.xsd
 * <p>
 * Not thread-safe.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class JUnitReportWriter {
    // NumberFormat is not thread-safe
    private final NumberFormat numberFormat = timeFormat();
    private final File dir;
    private XMLStreamWriter xml;

    private static final String CDATA_START = "<![CDATA[";
    private static final String CDATA_END = "]]>";

    private static NumberFormat timeFormat() {
        var format = NumberFormat.getInstance(Locale.US);
        format.setGroupingUsed(false);
        return format;
    }

    private void writeCData(String data) throws XMLStreamException {
        xml.writeCData(xmlText(data).replace(CDATA_END, "]]" + CDATA_END + CDATA_START + ">"));
    }

    /**
     * Returns the text with each character that XML does not allow written as its code, such as {@code &#0;} for the
     * null character. A message or a value may hold such a character, which would leave no report at all.
     */
    private static String xmlText(String text) {
        if (text.codePoints().allMatch(JUnitReportWriter::isXmlChar)) {
            return text;
        }
        var result = new StringBuilder(text.length() + 16);
        text.codePoints().forEach(c -> {
            if (isXmlChar(c)) {
                result.appendCodePoint(c);
            } else {
                result.append("&#").append(c).append(';');
            }
        });
        return result.toString();
    }

    private static boolean isXmlChar(int c) {
        return c == '\t' || c == '\n' || c == '\r' || c >= 0x20 && c <= 0xD7FF || c >= 0xE000 && c <= 0xFFFD
                || c >= 0x10000;
    }

    private void newLine() throws XMLStreamException {
        text("\n");
    }

    private String getCurrentDateTime() {
        return LocalDateTime.now(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
    }

    private String getTime(long nanos) {
        return numberFormat.format((double) nanos / 1000_000_000);
    }

    private void attr(String name, String value) throws XMLStreamException {
        xml.writeAttribute(name, xmlText(value));
    }

    private void start(String name) throws XMLStreamException {
        newLine();
        xml.writeStartElement(name);
    }

    private void end() throws XMLStreamException {
        newLine();
        xml.writeEndElement();
    }

    private void empty(String name) throws XMLStreamException {
        newLine();
        xml.writeEmptyElement(name);
    }

    private void text(String text) throws XMLStreamException {
        xml.writeCharacters(text);
    }

    void write(String suiteName, TestUnitsResults result) throws IOException, XMLStreamException {
        var filename = "TEST-" + suiteName + ".xml";

        var tests = result.getNumberOfTestUnits();
        var failures = result.getNumberOfAssertionFailures();
        var errors = result.getNumberOfErrors();
        var executionTime = result.getExecutionTime();
        List<ITestUnit> testUnits = result.getTestUnits();

        dir.mkdirs();
        var file = new File(dir, filename);
        XMLOutputFactory factory = XMLOutputFactory.newInstance();
        try (Writer writer = Files.newBufferedWriter(file.toPath())) {
            xml = factory.createXMLStreamWriter(writer);
            try {
                writeTestsuite(suiteName, tests, failures, errors, executionTime, testUnits);
            } finally {
                xml.flush();
                xml.close();
                xml = null;
            }
        }
    }

    private void writeTestsuite(String name,
                                int tests,
                                int failures,
                                int errors,
                                long executionTime,
                                List<ITestUnit> testUnits) throws XMLStreamException {

        xml.writeStartDocument("UTF-8", "1.0");
        start("testsuite");

        attr("name", name);
        attr("tests", String.valueOf(tests));
        attr("skipped", "0");
        attr("failures", String.valueOf(failures));
        attr("errors", String.valueOf(errors));
        attr("time", getTime(executionTime));
        attr("timestamp", getCurrentDateTime());

        for (ITestUnit test : testUnits) {
            writeTestcase(name, test);
        }

        end();
        newLine();
        xml.writeEndDocument();
    }

    private void writeTestcase(String testName, ITestUnit test) throws XMLStreamException {

        if (test.getResultStatus() == TR_OK) {
            empty("testcase");
        } else {
            start("testcase");
        }

        attr("name", test.getTest().getId());
        attr("classname", testName);
        attr("time", getTime(test.getExecutionTime()));

        writeErrorOrFailureElement(test);

        if (test.getResultStatus() != TR_OK) {
            end();
        }
    }

    private void writeErrorOrFailureElement(ITestUnit test) throws XMLStreamException {

        var testStatus = test.getResultStatus();
        switch (testStatus) {
            case TR_OK -> { /* a passed test has neither a failure nor an error element */ }
            case TR_NEQ -> {
                start("failure");
                attr("type", "ComparisonFailure");
                writeCData(failureMessage(test));
                end();
            }
            case TR_EXCEPTION -> {
                var throwable = (Throwable) test.getActualResult();
                start("error");
                attr("type", throwable.getClass().getName());
                if (throwable.getMessage() != null) {
                    attr("message", throwable.getMessage());
                }
                writeCData(ExceptionUtils.getStackTrace(throwable));
                end();
            }
            default -> throw new IllegalArgumentException("Unexpected TestStatus." + testStatus.name());
        }
    }

    private String failureMessage(ITestUnit testUnit) {
        var summaryBuilder = new StringBuilder();
        List<ComparedResult> comparisonResults = testUnit.getComparisonResults();
        for (ComparedResult comparisonResult : comparisonResults) {
            if (comparisonResult.getStatus() != TR_OK) {
                summaryBuilder.append('\n');
                if (comparisonResult.getFieldName() == null || ThisField.THIS.equals(comparisonResult.getFieldName())) {
                    summaryBuilder.append("Expected: <")
                            .append(TestMojo.valueText(comparisonResult.getExpectedValue()))
                            .append("> but was <")
                            .append(TestMojo.valueText(comparisonResult.getActualValue()))
                            .append('>');
                } else {
                    summaryBuilder.append("Field ")
                            .append(comparisonResult.getFieldName())
                            .append(" expected: <")
                            .append(TestMojo.valueText(comparisonResult.getExpectedValue()))
                            .append("> but was <")
                            .append(TestMojo.valueText(comparisonResult.getActualValue()))
                            .append('>');
                }
            }
        }
        return summaryBuilder.toString();
    }

}
