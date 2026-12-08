package org.openl.studio.projects.model.tests;

import java.util.Collection;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Singular;

import org.openl.rules.repository.api.Pageable;
import org.openl.studio.common.model.PageResponse;

public final class TestsExecutionSummary extends PageResponse<TestCaseExecutionResult> {

    @Getter
    @Parameter(description = "Total execution time of all tests in milliseconds")
    private final double executionTimeMs;

    @Getter
    @Parameter(description = """
            Total number of tests of the test tables run. Every test of a test table whose tested rules do not \
            compile is counted, and counted as failed""")
    private final int numberOfTests;

    @Getter
    @Parameter(description = "Total number of failed tests")
    private final int numberOfFailures;

    @Getter
    @Parameter(description = "Names of the test tables a run of all tests left out because they have compilation errors. They are not counted in numberOfTests or numberOfFailures.")
    private final List<String> notRunTables;

    @lombok.Builder(builderClassName = "Builder")
    private TestsExecutionSummary(double executionTimeMs,
                                  int numberOfTests,
                                  int numberOfFailures,
                                  List<String> notRunTables,
                                  long total,
                                  Pageable page,
                                  @Singular("putTestCase") List<TestCaseExecutionResult> testCases) {
        super(testCases, page, total);
        this.executionTimeMs = executionTimeMs;
        this.numberOfTests = numberOfTests;
        this.numberOfFailures = numberOfFailures;
        this.notRunTables = notRunTables;
    }

    @Override
    @Parameter(description = "List of test case execution results")
    @JsonProperty("testCases")
    public Collection<TestCaseExecutionResult> getContent() {
        return super.getContent();
    }

    public static class Builder {
        private List<String> notRunTables = List.of();
    }

}
