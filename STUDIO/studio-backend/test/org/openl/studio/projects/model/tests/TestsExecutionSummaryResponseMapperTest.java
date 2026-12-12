package org.openl.studio.projects.model.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.ref.Reference;
import java.lang.ref.SoftReference;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import org.junit.jupiter.api.Test;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.data.ITable;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.repository.api.Page;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.testmethod.ITestUnit;
import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.testmethod.TestDescription;
import org.openl.rules.testmethod.TestMethodBoundNode;
import org.openl.rules.testmethod.TestStatus;
import org.openl.rules.testmethod.TestSuite;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.testmethod.result.ComparedResult;
import org.openl.studio.config.ObjectSchemaGeneratorConfiguration;
import org.openl.studio.projects.model.ParameterValue;
import org.openl.studio.projects.service.tables.TableModules;
import org.openl.studio.projects.service.tests.RetainedTestUnit;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

class TestsExecutionSummaryResponseMapperTest {

    @Test
    void mapsUnexpectedExceptionWithoutAssertions() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);

        when(results.getNumberOfTests()).thenReturn(1);
        when(results.getNumberOfFailures()).thenReturn(1);
        when(results.getFilteredTestUnits(true, 5)).thenReturn(List.of(testUnit));
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);

        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_EXCEPTION);
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(testUnit.getErrors()).thenReturn(List.of(new OpenLMessage("Compilation failed", Severity.ERROR)));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);

        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");
        var result = mapper.mapToTestCaseResult(results, new TestExecutionSummaryQuery(true, 5, false, false));

        assertEquals(1, result.numberOfTests());
        assertEquals(1, result.numberOfFailures());
        var mappedUnit = result.testUnits().getFirst();
        assertEquals(TestStatus.TR_EXCEPTION, mappedUnit.status());
        assertTrue(mappedUnit.testAssertions().isEmpty());
        assertEquals("Compilation failed", mappedUnit.errors().getFirst().summary());
        verify(testUnit, never()).getComparisonResults();
    }

    /**
     * A case that expects values while the tested rule throws a user error lists every expected value under the title
     * of its result column, next to the message of the error.
     */
    @Test
    void namesTheResultColumnsOfACaseThatGotAnError() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[]{"Check", "Doubled"});
        when(results.getTestErrorColumnDisplayNames()).thenReturn(new String[0]);
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_NEQ);
        when(testUnit.getActualResult()).thenReturn(new IllegalStateException("Too big"));
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(testUnit.getComparisonResults()).thenReturn(List.of(
                new ComparedResult("$Value$Check", 234, "Too big", TestStatus.TR_NEQ),
                new ComparedResult("$Value$Doubled", 468, "Too big", TestStatus.TR_NEQ)));
        when(test.getExpectedResult()).thenReturn(new Object());
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var assertions = mapper.mapToTestUnitResult(results, testUnit, new TestExecutionSummaryQuery(false, 5, false,
                false)).testAssertions();

        assertEquals(List.of("Check", "Doubled"),
                assertions.stream().map(TestAssertionExecutionResult::description).toList());
        assertEquals("234", assertions.getFirst().expectedValue().toString());
        assertEquals("\"Too big\"", assertions.getFirst().actualValue().toString());
    }

    /** Two columns of a test table described alike: their assertions name the field each compares. */
    @Test
    void namesTheFieldOfAnAssertionWhoseDescriptionAnotherShares() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[]{"Tier 1 Rate", "Tier 1 Rate", "Total"});
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_NEQ);
        when(testUnit.getActualResult()).thenReturn(new Object());
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(testUnit.getComparisonResults()).thenReturn(List.of(
                new ComparedResult("$RateCard.$ManualRate", 2.55, 2.68, TestStatus.TR_NEQ),
                new ComparedResult("$RateCard.$FormulaRate", 2.55, 2.68, TestStatus.TR_NEQ),
                new ComparedResult("$Total", 10, 10, TestStatus.TR_OK)));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var assertions = mapper.mapToTestUnitResult(results, testUnit, new TestExecutionSummaryQuery(false, 5, false,
                false)).testAssertions();

        assertEquals(Arrays.asList("$RateCard.$ManualRate", "$RateCard.$FormulaRate", null),
                assertions.stream().map(TestAssertionExecutionResult::field).toList());
    }

    /**
     * A test table whose tested rules do not compile runs none of its cases. Every one of them counts as a test and
     * as a failure, so the table and the summary never report more failures than tests.
     */
    @Test
    void countsEveryCaseOfATableWhoseTestedRulesDoNotCompileAsAFailedTest() {
        var testSuite = mockTestSuite();
        var tests = new TestDescription[]{mock(TestDescription.class), mock(TestDescription.class),
                mock(TestDescription.class)};
        when(testSuite.getTests()).thenReturn(tests);
        var results = new TestUnitsResults(testSuite);
        results.setTestedRulesHaveErrors(true);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var table = mapper.mapToTestCaseResult(results, TestExecutionSummaryQuery.lazy());
        var summary = mapper.mapExecutionSummary(List.of(results), List.of(), TestExecutionSummaryQuery.lazy(),
                Page.of(0, 10));

        assertEquals(3, table.numberOfTests());
        assertEquals(3, table.numberOfFailures());
        assertTrue(table.testUnits().isEmpty(), "No case has run");
        assertEquals(3, summary.getNumberOfTests());
        assertEquals(3, summary.getNumberOfFailures());
    }

    /**
     * A test table of a project the tested one depends on names that project with its module, so it can be opened
     * there. A test table of the tested project names its module alone.
     */
    @Test
    void namesTheProjectOfATestTableWrittenInADependency() {
        var dependency = new TestUnitsResults(mockTestSuite());
        var own = new TestUnitsResults(mockTestSuite());
        when(own.getTestSuite().getUri()).thenReturn("file://main.xlsx#Sheet1!A1");
        var modules = mock(TableModules.class);
        when(modules.locationOf("file://test.xlsx#Sheet1!A1"))
                .thenReturn(new TableModules.TableLocation("example2", "dependency", "NotClickable"));
        when(modules.locationOf("file://main.xlsx#Sheet1!A1"))
                .thenReturn(new TableModules.TableLocation("Main", "p1", "Sample Project"));
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                modules, "p1");

        var ofDependency = mapper.mapToTestCaseResult(dependency, TestExecutionSummaryQuery.lazy());
        var ofOwn = mapper.mapToTestCaseResult(own, TestExecutionSummaryQuery.lazy());

        assertEquals("example2", ofDependency.module());
        assertEquals("dependency", ofDependency.projectId());
        assertEquals("Main", ofOwn.module());
        assertNull(ofOwn.projectId());
    }

    /**
     * A test table whose project cannot be addressed names no module: a link to that module would lead into the
     * tested project, where no such table is written.
     */
    @Test
    void namesNoModuleOfATestTableWhoseProjectIsUnknown() {
        var results = new TestUnitsResults(mockTestSuite());
        var modules = mock(TableModules.class);
        when(modules.locationOf("file://test.xlsx#Sheet1!A1"))
                .thenReturn(new TableModules.TableLocation("example2", null, null));
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                modules, "p1");

        var table = mapper.mapToTestCaseResult(results, TestExecutionSummaryQuery.lazy());

        assertNull(table.module());
        assertNull(table.projectId());
    }

    /** A test table written transposed says so; one written the usual way round says nothing. */
    @Test
    void saysATestTableIsWrittenTransposed() {
        var usual = new TestUnitsResults(mockTestSuite());
        var transposed = new TestUnitsResults(mockTestSuite());
        var node = mock(TestMethodBoundNode.class);
        var data = mock(ITable.class);
        var header = mock(IGridTable.class);
        var body = mock(ILogicalTable.class);
        when(transposed.getTestSuite().getTestSuiteMethod().getBoundNode()).thenReturn(node);
        when(node.getTable()).thenReturn(data);
        when(data.getData()).thenReturn(body);
        when(data.getHeaderTable()).thenReturn(header);
        when(header.isNormalOrientation()).thenReturn(false);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        assertNull(mapper.mapToTestCaseResult(usual, TestExecutionSummaryQuery.lazy()).transposed());
        var ofTransposed = mapper.mapToTestCaseResult(transposed, TestExecutionSummaryQuery.lazy());
        assertEquals(Boolean.TRUE, ofTransposed.transposed());
    }

    /**
     * A page of the summary says how many test tables ran in all, so a screen can page through them.
     */
    @Test
    void reportsHowManyTestTablesRan() {
        var first = mock(TestUnitsResults.class);
        var second = mock(TestUnitsResults.class);
        mockTestTable(first);
        mockTestTable(second);
        when(first.getName()).thenReturn("AlphaTest");
        when(second.getName()).thenReturn("BetaTest");
        when(first.getFilteredTestUnits(false, 5)).thenReturn(List.of());
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var summary = mapper.mapExecutionSummary(List.of(first, second), List.of(), TestExecutionSummaryQuery.lazy(),
                Page.of(0, 1));

        assertEquals(2L, summary.getTotal());
        assertEquals(1, summary.getContent().size());
    }

    /**
     * The compound result carries the whole value the rule returned, and not only the values the test compares.
     */
    @Test
    void carriesTheWholeReturnedValueOnRequest() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getFilteredTestUnits(false, 5)).thenReturn(List.of(testUnit));
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[0]);
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        when(testUnit.getComparisonResults()).thenReturn(List.of());
        when(testUnit.getActualResult()).thenReturn(42);
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(testUnit.getErrors()).thenReturn(List.of());
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var asked = mapper.mapToTestCaseResult(results, new TestExecutionSummaryQuery(false, 5, true, false));
        var plain = mapper.mapToTestCaseResult(results, new TestExecutionSummaryQuery(false, 5, false, false));

        assertEquals(42, asked.testUnits().getFirst().result().value().asInt());
        assertNull(plain.testUnits().getFirst().result());

        // A run table states no expectation: what its case returned is the result of the case, asked for or not.
        when(results.getTestSuite().getTestSuiteMethod().isRunMethod()).thenReturn(true);
        var run = mapper.mapToTestCaseResult(results, new TestExecutionSummaryQuery(false, 5, false, false));
        assertEquals(42, run.testUnits().getFirst().result().value().asInt());
    }

    /** A single case is read with the schema of every value only when it is asked for. */
    @Test
    void writesTheSchemasOfACaseOnlyWhenTheyAreAskedFor() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[]{"Name"});
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[0]);
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        when(testUnit.getActualResult()).thenReturn(Map.of("premium", 150));
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(test.getExecutionParams()).thenReturn(new ParameterWithValueDeclaration[]{
                new ParameterWithValueDeclaration("name", "Sara", JavaOpenClass.STRING)});
        var objectMapper = new ObjectMapper();
        var mapper = new TestsExecutionSummaryResponseMapper(objectMapper,
                new ObjectSchemaGeneratorConfiguration().schemaGenerator(objectMapper), null, TableModules.none(),
                "p1");

        var plain = mapper.mapToTestUnitResult(results, testUnit, TestExecutionSummaryQuery.inFull(false));
        var described = mapper.mapToTestUnitResult(results, testUnit, TestExecutionSummaryQuery.inFull(true));

        assertEquals(150, plain.result().value().get("premium").asInt());
        assertNull(plain.result().schema());
        assertNull(plain.parameters().getFirst().schema());
        assertNotNull(described.result().schema());
        assertNotNull(described.parameters().getFirst().schema());
    }

    @Test
    void refersToAnInputWithInnerStructureWhenLazyValuesAreAsked() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        var type = mock(IOpenClass.class);
        mockTestTable(results);
        when(results.getFilteredTestUnits(false, 5)).thenReturn(List.of(testUnit));
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[]{"Driver"});
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[0]);
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        when(testUnit.getComparisonResults()).thenReturn(List.of());
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(testUnit.getErrors()).thenReturn(List.of());
        when(test.getExecutionParams()).thenReturn(new ParameterWithValueDeclaration[]{
                new ParameterWithValueDeclaration("driver", Map.of("name", "Sara"), type)});
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var lazy = firstParameter(mapper, results, true);
        var full = firstParameter(mapper, results, false);

        assertEquals(Boolean.TRUE, lazy.lazy());
        assertNull(lazy.value(), "the value itself is left out, and read when it is asked for");
        assertEquals("Driver", lazy.description());
        assertEquals("Sara", full.value().get("name").asText());
    }

    /**
     * A whole value that was given back to free memory is no longer there to write: the case refers to it, whatever
     * the summary is asked for, and the rest of it reads as before.
     */
    @Test
    void refersToAWholeReturnedValueThatWasReleased() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[0]);
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        when(testUnit.getActualResult()).thenReturn(Map.of("premium", 150));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(test.getId()).thenReturn("1");
        var released = retained(testUnit, value -> new SoftReference<>(null));
        when(results.getFilteredTestUnits(false, 5)).thenReturn(List.of(released));
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var listed = mapper.mapToTestCaseResult(results, new TestExecutionSummaryQuery(false, 5, true, true))
                .testUnits().getFirst();
        var read = mapper.mapToTestUnitResult(results, released, TestExecutionSummaryQuery.inFull(true));

        assertEquals(Boolean.TRUE, listed.result().lazy());
        assertEquals("result", listed.result().name());
        assertNull(listed.result().value());
        assertEquals(TestStatus.TR_OK, listed.status());
        assertEquals(Boolean.TRUE, read.result().lazy());
        assertNull(read.result().value());
        assertNull(read.result().schema());
    }

    /**
     * A compared value with inner structure that was given back to free memory is no longer there to write: the
     * comparison refers to it, and keeps its outcome.
     */
    @Test
    void refersToAComparedValueThatWasReleased() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[]{"Result"});
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        var premium = Map.of("premium", 150);
        when(testUnit.getActualResult()).thenReturn(premium);
        when(testUnit.getComparisonResults())
                .thenReturn(List.of(new ComparedResult("_res_", Map.of("premium", 150), premium, TestStatus.TR_OK)));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var released = retained(testUnit, value -> new SoftReference<>(null));
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var assertion = mapper.mapToTestUnitResult(results, released, new TestExecutionSummaryQuery(false, 5, false,
                true)).testAssertions().getFirst();

        assertEquals(Boolean.TRUE, assertion.actualLazy());
        assertNull(assertion.actualValue());
        assertEquals(TestStatus.TR_OK, assertion.status());
        // The expected value has inner structure too, and a summary asked for lazy values refers to it.
        assertEquals(Boolean.TRUE, assertion.expectedLazy());
    }

    /**
     * A summary asked for lazy values refers to a compared value with inner structure, the one that came out and the
     * one expected alike: a table that compares whole spreadsheet results would write every one of them. A plain
     * compared value is written, and a summary asked for the values writes them all.
     */
    @Test
    void refersToComparedValuesWithInnerStructureWhenLazyValuesAreAsked() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[]{"Result", "Total"});
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_NEQ);
        var premium = Map.of("premium", 150);
        when(testUnit.getActualResult()).thenReturn(premium);
        when(testUnit.getComparisonResults()).thenReturn(List.of(
                new ComparedResult("_res_", Map.of("premium", 150), premium, TestStatus.TR_OK),
                new ComparedResult("total", 150, 140, TestStatus.TR_NEQ)));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var kept = retained(testUnit, SoftReference::new);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var lazy = mapper.mapToTestUnitResult(results, kept, new TestExecutionSummaryQuery(false, 5, false, true))
                .testAssertions();
        var full = mapper.mapToTestUnitResult(results, kept, new TestExecutionSummaryQuery(false, 5, false, false))
                .testAssertions();

        var whole = lazy.getFirst();
        assertEquals(Boolean.TRUE, whole.actualLazy());
        assertNull(whole.actualValue());
        assertEquals(Boolean.TRUE, whole.expectedLazy());
        assertNull(whole.expectedValue());
        var total = lazy.getLast();
        assertEquals(140, total.actualValue().asInt());
        assertEquals(150, total.expectedValue().asInt());
        assertNull(total.actualLazy());
        assertNull(total.expectedLazy());
        assertEquals(150, full.getFirst().actualValue().get("premium").asInt());
        assertEquals(150, full.getFirst().expectedValue().get("premium").asInt());
        assertNull(full.getFirst().expectedLazy());
        Reference.reachabilityFence(premium);
    }

    /**
     * A summary asked for lazy values writes a compared range as the text of its bounds, not as a reference to open.
     * A summary asked for the values writes it as the object mapper does.
     */
    @Test
    void writesAComparedRangeAsItsTextWhenLazyValuesAreAsked() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[]{"Range"});
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_NEQ);
        var actual = new IntRange(6, 10);
        when(testUnit.getActualResult()).thenReturn(actual);
        when(testUnit.getComparisonResults())
                .thenReturn(List.of(new ComparedResult("_res_", new IntRange(1, 5), actual, TestStatus.TR_NEQ)));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var kept = retained(testUnit, SoftReference::new);
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var lazy = mapper.mapToTestUnitResult(results, kept, new TestExecutionSummaryQuery(false, 5, false, true))
                .testAssertions()
                .getFirst();
        var full = mapper.mapToTestUnitResult(results, kept, new TestExecutionSummaryQuery(false, 5, false, false))
                .testAssertions()
                .getFirst();

        assertNull(lazy.actualLazy());
        assertEquals("[6..10]", lazy.actualValue().asText());
        assertNull(lazy.expectedLazy());
        assertEquals("[1..5]", lazy.expectedValue().asText());
        assertEquals(6, full.actualValue().get("min").asInt());
        Reference.reachabilityFence(actual);
    }

    /** Values a case still holds are written as they are, and nothing is referred to. */
    @Test
    void writesTheValuesACaseStillHolds() {
        var results = mock(TestUnitsResults.class);
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        mockTestTable(results);
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[]{"Result"});
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        var premium = Map.of("premium", 150);
        when(testUnit.getActualResult()).thenReturn(42);
        when(testUnit.getComparisonResults())
                .thenReturn(List.of(new ComparedResult("_res_", Map.of("premium", 150), premium, TestStatus.TR_OK)));
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var kept = retained(testUnit, SoftReference::new);
        when(results.getFilteredTestUnits(false, 5)).thenReturn(List.of(kept));
        var mapper = new TestsExecutionSummaryResponseMapper(new ObjectMapper(), mock(SchemaGenerator.class), null,
                TableModules.none(), "p1");

        var listed = mapper.mapToTestCaseResult(results, new TestExecutionSummaryQuery(false, 5, true, false))
                .testUnits().getFirst();

        assertEquals(42, listed.result().value().asInt());
        var assertion = listed.testAssertions().getFirst();
        assertEquals(150, assertion.actualValue().get("premium").asInt());
        assertNull(assertion.actualLazy());
        Reference.reachabilityFence(premium);
    }

    private static ParameterValue firstParameter(TestsExecutionSummaryResponseMapper mapper,
                                                 TestUnitsResults results,
                                                 boolean lazyValues) {
        var query = new TestExecutionSummaryQuery(false, 5, false, lazyValues);
        return mapper.mapToTestCaseResult(results, query).testUnits().getFirst().parameters().getFirst();
    }

    private static void mockTestTable(TestUnitsResults results) {
        var testSuite = mockTestSuite();
        when(results.getTestSuite()).thenReturn(testSuite);
    }

    private static TestSuite mockTestSuite() {
        var testSuite = mock(TestSuite.class);
        var testMethod = mock(TestSuiteMethod.class);
        var methodInfo = mock(IMemberMetaInfo.class);
        var syntaxNode = mock(TableSyntaxNode.class);
        var properties = mock(ITableProperties.class);

        when(testSuite.getTestSuiteMethod()).thenReturn(testMethod);
        when(testSuite.getUri()).thenReturn("file://test.xlsx#Sheet1!A1");
        when(testMethod.getInfo()).thenReturn(methodInfo);
        when(testMethod.getSyntaxNode()).thenReturn(syntaxNode);
        when(methodInfo.getSyntaxNode()).thenReturn(syntaxNode);
        when(syntaxNode.getTableProperties()).thenReturn(properties);
        when(properties.getName()).thenReturn("BrokenTest");
        return testSuite;
    }

    /** The case as a run keeps it, holding its values through the references the holder makes. */
    private static RetainedTestUnit retained(ITestUnit unit, Function<Object, Reference<Object>> holder) {
        return new RetainedTestUnit(unit, mock(TestSuiteMethod.class), (method, test) -> {
            throw new AssertionError("the mapper runs no case again");
        }, holder);
    }
}
