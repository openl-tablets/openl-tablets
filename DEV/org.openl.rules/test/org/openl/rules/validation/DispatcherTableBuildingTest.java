package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.message.Severity;
import org.openl.rules.BaseOpenlBuilderHelper;

class DispatcherTableBuildingTest extends BaseOpenlBuilderHelper {
    private static final String SRC = "test/rules/overload/DispatcherTest.xlsx";

    public DispatcherTableBuildingTest() {
        super(SRC);
    }

    @Test
    void checkKeywordsInSignature() {
        assertNotNull(findDispatcherForMethod("arraysTest"));
        assertNotNull(findDispatcherForMethod("keywordsTest"));
        assertTrue(getCompiledOpenClass().getAllMessages()
                .stream()
                .allMatch(message -> message.getSeverity() == Severity.INFO));
    }
}
