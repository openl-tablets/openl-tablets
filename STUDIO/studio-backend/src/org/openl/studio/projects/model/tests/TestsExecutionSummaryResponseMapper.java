package org.openl.studio.projects.model.tests;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import org.jspecify.annotations.Nullable;

import org.openl.rules.calc.SpreadsheetResultBeanPropertyNamingStrategy;
import org.openl.rules.lang.xls.TableSyntaxNodeUtils;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.rest.compile.MessageDescription;
import org.openl.rules.testmethod.ITestUnit;
import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.testmethod.TestStatus;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.testmethod.result.ComparedResult;
import org.openl.studio.projects.model.ExecutionValueLevels;
import org.openl.studio.projects.model.ExecutionValueMapper;
import org.openl.studio.projects.model.ParameterValue;
import org.openl.studio.projects.service.tables.TableLayouts;
import org.openl.studio.projects.service.tables.TableModules;
import org.openl.studio.projects.service.tables.TableModules.TableLocation;
import org.openl.studio.projects.service.tests.RetainedTestUnit;

public class TestsExecutionSummaryResponseMapper {

    private static final double NANOS_IN_MILLISECOND = 1_000_000.0;

    /** The name the whole returned value of a case is written under. */
    private static final String RESULT_NAME = "result";

    private static final Comparator<TestUnitsResults> TEST_COMPARATOR = Comparator
            .nullsLast(Comparator.comparingInt(TestUnitsResults::getNumberOfFailures).reversed()
                    .thenComparing(TestUnitsResults::getName));

    private final ObjectMapper objectMapper;
    private final ExecutionValueMapper valueMapper;
    /**
     * The modules of the tested project and of the projects it depends on, so every table reported says where it is
     * read.
     */
    private final TableModules tableModules;

    /** The identifier of the tested project, which a table written in it does not repeat. */
    private final String projectId;

    /**
     * @param tableModules the modules the tested tables are written in, each addressed by its project
     * @param projectId    the identifier of the tested project
     */
    public TestsExecutionSummaryResponseMapper(ObjectMapper objectMapper,
                                               SchemaGenerator schemaGenerator,
                                               SpreadsheetResultBeanPropertyNamingStrategy sprNamingStrategy,
                                               TableModules tableModules,
                                               String projectId) {
        this.objectMapper = objectMapper;
        this.valueMapper = new ExecutionValueMapper(objectMapper, schemaGenerator, sprNamingStrategy);
        this.tableModules = tableModules;
        this.projectId = projectId;
    }

    public TestsExecutionSummary mapExecutionSummary(List<TestUnitsResults> testUnitsResults,
                                                     List<String> notRunTables,
                                                     TestExecutionSummaryQuery query,
                                                     Pageable page) {
        var builder = TestsExecutionSummary.builder().page(page).total(testUnitsResults.size())
                .notRunTables(notRunTables);
        calculateSummaryStats(testUnitsResults, builder);
        testUnitsResults.stream()
                .sorted(TEST_COMPARATOR)
                .skip(page.getOffset())
                .limit(page.getPageSize())
                .map(testCase -> mapToTestCaseResult(testCase, query))
                .forEach(builder::putTestCase);
        return builder.build();
    }

    private static void calculateSummaryStats(List<TestUnitsResults> testUnitsResults,
                                              TestsExecutionSummary.Builder builder) {
        var executionTimeMs = 0D;
        var numberOfTests = 0;
        var numberOfFailures = 0;
        for (TestUnitsResults testCase : testUnitsResults) {
            executionTimeMs += testCase.getExecutionTime() / NANOS_IN_MILLISECOND;
            numberOfTests += testCase.getNumberOfTests();
            numberOfFailures += testCase.getNumberOfFailures();
        }
        builder.executionTimeMs(executionTimeMs)
                .numberOfTests(numberOfTests)
                .numberOfFailures(numberOfFailures);
    }

    /**
     * Writes the results of a test table.
     *
     * <p>A test table of a project the tested one depends on says which project it is written in, so a reader can
     * be sent to it there. A test table whose project is not known says no module either: a reader would be sent to
     * the module in the tested project.
     *
     * <p>A test table written transposed, its cases across the columns, says so. A screen then lays its results out
     * the same way.
     *
     * @param testCase the results of the test table
     * @param query    what the summary is asked for
     */
    public TestCaseExecutionResult mapToTestCaseResult(TestUnitsResults testCase, TestExecutionSummaryQuery query) {
        var where = openedAt(testCase);
        var suite = testCase.getTestSuite().getTestSuiteMethod();
        var builder = TestCaseExecutionResult.builder()
                .name(TableSyntaxNodeUtils.getTestName(suite))
                .tableId(testCase.getTestSuite().getTableId())
                .module(where == null ? null : where.module())
                .projectId(where == null || projectId.equals(where.projectId()) ? null : where.projectId())
                .description(suite.getSyntaxNode().getTableProperties().getDescription())
                .executionTimeMs(testCase.getExecutionTime() / NANOS_IN_MILLISECOND)
                .numberOfTests(testCase.getNumberOfTests())
                .numberOfFailures(testCase.getNumberOfFailures())
                // A Run table states no expected values, so its cases neither pass nor fail.
                .runTable(suite.isRunMethod() ? Boolean.TRUE : null)
                // A screen lays the results out the way the table is written.
                .transposed(TableLayouts.isTransposed(suite) ? Boolean.TRUE : null);

        testCase.getFilteredTestUnits(query.failedOnly(), query.failures()).stream()
                .map(testUnit -> mapToTestUnitResult(testCase, testUnit, query))
                .forEach(builder::testUnit);
        return builder.build();
    }

    /** Where a test table is opened: the module holding it, in a project known by its identifier. */
    private @Nullable TableLocation openedAt(TestUnitsResults testCase) {
        var where = tableModules.locationOf(testCase.getTestSuite().getUri());
        return where == null || where.projectId() == null ? null : where;
    }

    /**
     * Writes one case of a test table: what it was given, what came out and how the two compare.
     *
     * @param testCase the results of the test table the case belongs to
     * @param testUnit the case
     * @param query    what the summary is asked for
     */
    public TestUnitExecutionResult mapToTestUnitResult(TestUnitsResults testCase,
                                                       ITestUnit testUnit,
                                                       TestExecutionSummaryQuery query) {
        // A run table states no expectation to compare against, so what its case returned is the result of
        // the case: it is written whether or not the whole result was asked for.
        var runTable = testCase.getTestSuite().getTestSuiteMethod().isRunMethod();
        var wholeResultAsked = query.compoundResult() || runTable;
        // Read once: a value held softly can be given back to free memory between two reads.
        var actualResult = testUnit.getActualResult();
        var builder = TestUnitExecutionResult.builder()
                .id(testUnit.getTest().getId())
                .description(testUnit.getTest().getDescription())
                .status(testUnit.getResultStatus())
                .executionTimeMs(testUnit.getExecutionTime() / NANOS_IN_MILLISECOND)
                .result(wholeResultAsked ? wholeResult(actualResult, query) : null);

        // Map test assertions. Skip them for TR_EXCEPTION (unexpected exception thrown by the test)
        // to mirror the legacy RichFaces UI (test.xhtml renders only #{testCase.errors} when
        // compareResult == 'TR_EXCEPTION'). Such tests have no _error_ columns so column display
        // names are empty, which previously caused ArrayIndexOutOfBoundsException.
        if (testUnit.getResultStatus() != TestStatus.TR_EXCEPTION) {
            var results = testUnit.getComparisonResults();
            // An error compared with an expected result is reported for the result columns
            var resultColumnNames = actualResult instanceof Exception && testUnit.getTest().getExpectedResult() == null
                    ? testCase.getTestErrorColumnDisplayNames()
                    : testCase.getTestResultColumnDisplayNames();
            var descriptions = IntStream.range(0, results.size())
                    .mapToObj(i -> i < resultColumnNames.length ? resultColumnNames[i] : null)
                    .toList();
            // A description two columns share does not tell which field an assertion compares
            var counts = new HashMap<String, Integer>();
            descriptions.forEach(description -> counts.merge(description, 1, Integer::sum));
            IntStream.range(0, results.size())
                    .mapToObj(i -> mapToTestAssertionResult(results.get(i),
                            descriptions.get(i),
                            counts.get(descriptions.get(i)) > 1 ? results.get(i).getFieldName() : null,
                            query))
                    .forEach(builder::testAssertion);
        }

        // Map execution parameters
        var executionParams = testUnit.getTest().getExecutionParams();
        var executionParamNames = testCase.getTestDataColumnDisplayNames();
        IntStream.range(0, executionParams.length)
                .mapToObj(i -> query.lazyValues()
                        ? valueMapper.writeParameterLazily(executionParams[i], executionParamNames[i])
                        : valueMapper.writeParameter(executionParams[i], executionParamNames[i], query.includeSchema()))
                .forEach(builder::parameter);

        // Map context parameters
        var contextParams = testUnit.getContextParams(testCase);
        var contextParamNames = testCase.getContextColumnDisplayNames();
        IntStream.range(0, contextParams.length).mapToObj(i -> {
            var contextParam = contextParams[i];
            return ParameterValue.builder()
                    .name(contextParam.getName())
                    .value(objectMapper.valueToTree(contextParam.getValue()))
                    .description(contextParamNames[i])
                    .build();
        }).forEach(builder::contextParameter);

        testUnit.getErrors().stream()
                .map(message -> new MessageDescription(message.getId(), message.getSummary(), message.getSeverity()))
                .sorted(Comparator.comparing(MessageDescription::severity).thenComparing(MessageDescription::id))
                .forEach(builder::error);

        return builder.build();
    }

    /**
     * Writes a compared value in the shape it is published in.
     *
     * <p>A test that states no expectation reports it as an explicit {@code null}, which tells the reader that the
     * assertion has no expected value rather than that the field is missing.
     *
     * <p>A summary asked for lazy values is only read, so a value that opens into no lines is written as it is
     * shown: a range as the text of its bounds.
     */
    private JsonNode writeAssertionValue(@Nullable Object value, TestExecutionSummaryQuery query) {
        return query.lazyValues()
                ? ExecutionValueLevels.plain(objectMapper, value)
                : objectMapper.valueToTree(valueMapper.convert(value));
    }

    /**
     * The whole value the tested rule returned, for a summary asked with {@code compoundResult}.
     *
     * <p>A test that ended in an exception returns the exception itself, which the errors of the unit report
     * instead.
     *
     * <p>A summary asked for lazy values refers to a value with inner structure instead of writing it, and
     * carries no schema: the screen that asks for them only reads the values.
     *
     * <p>A value that was given back to free memory is no longer there to write, so it is referred to whatever
     * the summary is asked for: reading the case runs it again for the value.
     */
    private @Nullable ParameterValue wholeResult(@Nullable Object actualResult, TestExecutionSummaryQuery query) {
        if (actualResult instanceof Throwable) {
            return null;
        }
        if (RetainedTestUnit.isReleased(actualResult)) {
            return ParameterValue.builder().name(RESULT_NAME).lazy(true).build();
        }
        if (query.lazyValues()) {
            // A returned value with inner structure is the largest thing a case carries; it waits to be asked for.
            return valueMapper.writeParameterLazily(new ParameterWithValueDeclaration("actual", actualResult), null)
                    .toBuilder()
                    .name(RESULT_NAME)
                    .build();
        }
        var converted = valueMapper.convert(actualResult);
        return ParameterValue.builder()
                .name(RESULT_NAME)
                .value(valueMapper.writeConverted(converted))
                .schema(query.includeSchema() ? valueMapper.schemaOf(converted) : null)
                .build();
    }

    /**
     * Writes a comparison of a case.
     *
     * <p>A summary asked for lazy values refers to a compared value with inner structure instead of writing it, the
     * one that came out and the one expected alike: a table that compares whole spreadsheet results would write
     * every one of them. A value given back to free memory is referred to whatever the summary is asked for.
     */
    private TestAssertionExecutionResult mapToTestAssertionResult(ComparedResult assertion,
                                                                  @Nullable String description,
                                                                  @Nullable String field,
                                                                  TestExecutionSummaryQuery query) {
        // Read once: a value held softly can be given back to free memory between two reads.
        var actualValue = assertion.getActualValue();
        var expectedValue = assertion.getExpectedValue();
        var actualLazy = RetainedTestUnit.isReleased(actualValue) || referredTo(actualValue, query);
        var expectedLazy = referredTo(expectedValue, query);
        return TestAssertionExecutionResult.builder()
                .status(assertion.getStatus())
                .actualValue(actualLazy ? null : writeAssertionValue(actualValue, query))
                .actualLazy(actualLazy ? Boolean.TRUE : null)
                .expectedValue(expectedLazy ? null : writeAssertionValue(expectedValue, query))
                .expectedLazy(expectedLazy ? Boolean.TRUE : null)
                .description(description)
                .field(field)
                .build();
    }

    /** Whether a summary refers to a value instead of writing it: it is asked for lazy values, and the value opens. */
    private boolean referredTo(@Nullable Object value, TestExecutionSummaryQuery query) {
        return query.lazyValues() && ExecutionValueLevels.opensIntoLines(objectMapper, value);
    }
}
