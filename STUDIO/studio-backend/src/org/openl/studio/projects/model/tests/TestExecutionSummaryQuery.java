package org.openl.studio.projects.model.tests;

/**
 * What a summary of a test run is read with.
 *
 * @param failedOnly     whether only the failed test units are written
 * @param failures       the most failed test units written; a count of -1 writes every one of them
 * @param compoundResult whether every test unit also carries the whole value the tested rule returned
 * @param lazyValues     whether a test input with inner structure is referred to instead of written, and no schema
 *                       is written at all
 * @param includeSchema  whether every value written out comes with the JSON schema describing it
 */
public record TestExecutionSummaryQuery(boolean failedOnly,
                                        int failures,
                                        boolean compoundResult,
                                        boolean lazyValues,
                                        boolean includeSchema) {

    /** How many failed test units a summary writes unless it is asked for another count. */
    public static final int DEFAULT_FAILURES = 5;

    private static final TestExecutionSummaryQuery LAZY = new TestExecutionSummaryQuery(false,
            DEFAULT_FAILURES,
            false,
            true);

    /**
     * What a summary is read with: every value written out comes with the schema describing it, and none comes
     * when the values are only referred to.
     */
    public TestExecutionSummaryQuery(boolean failedOnly, int failures, boolean compoundResult, boolean lazyValues) {
        this(failedOnly, failures, compoundResult, lazyValues, !lazyValues);
    }

    /**
     * Every case, the way the screen reads the results: a value with inner structure is referred to instead of
     * written, and no schema is written. It is what a test table is announced with as soon as it has run.
     */
    public static TestExecutionSummaryQuery lazy() {
        return LAZY;
    }

    /**
     * Every value written out, the whole returned value included. It is what a single case is read with.
     *
     * @param includeSchema whether every value comes with the schema describing it
     */
    public static TestExecutionSummaryQuery inFull(boolean includeSchema) {
        return new TestExecutionSummaryQuery(false, DEFAULT_FAILURES, true, false, includeSchema);
    }
}
