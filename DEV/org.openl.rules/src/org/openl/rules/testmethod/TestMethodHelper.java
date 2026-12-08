package org.openl.rules.testmethod;

public final class TestMethodHelper {

    private TestMethodHelper() {
        // Utility class
    }

    /**
     * Field name for the expected result in test
     */
    public static final String EXPECTED_RESULT_NAME = "_res_";

    /**
     * Field name for the expecting eror in test
     */
    public static final String EXPECTED_ERROR = "_error_";

    /**
     * Field name for defining runtime context in test
     */
    public static final String CONTEXT_NAME = "_context_";

    /**
     * Field name for test unit description in test
     */
    public static final String DESCRIPTION_NAME = "_description_";
}
