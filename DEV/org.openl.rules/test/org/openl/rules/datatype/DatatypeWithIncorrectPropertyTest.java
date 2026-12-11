package org.openl.rules.datatype;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.rules.BaseOpenlBuilderHelper;

class DatatypeWithIncorrectPropertyTest extends BaseOpenlBuilderHelper {
    public DatatypeWithIncorrectPropertyTest() {
        super("test/rules/datatype/DatatypeWithIncorrectProperty.xlsx");
    }

    @Test
    void testHaveOnlyOneError() {
        var compiledOpenClass = getCompiledOpenClass();

        assertTrue(compiledOpenClass.hasErrors(), "Expected an error in the project");
        assertEquals(1, compiledOpenClass.getAllMessages().size(), "Datatype must have only one error");
        var error = compiledOpenClass.getAllMessages().iterator().next();
        assertEquals("Property 'precision' cannot be defined in 'Datatype' table.",
                error.getSummary(),
                "Incorrect error message");
        assertTrue(error.getSourceLocation().endsWith("?sheet=Sheet1&cell=E7"),
                "The error marks the cell that names the property: " + error.getSourceLocation());
    }
}
