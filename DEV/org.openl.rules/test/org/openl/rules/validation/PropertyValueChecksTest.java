package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Checks that a property value that breaks its pattern or is not unique is reported on the cell of the property.
 *
 * @author Yury Molchan
 */
class PropertyValueChecksTest {

    // The tables f and g give the id X1, and the table h gives the id "bad id!".
    private static final String SRC = "test/rules/validation/PropertyValueChecks.xlsx";

    // The rule f and its Test table fTest give the name Same.
    private static final String TEST_TABLE_SRC = "test/rules/validation/UniqueNameOfTestTable.xlsx";

    @Test
    void marksTheCellOfTheProperty() {
        assertEquals(List.of("Found non-unique value 'X1' for table property 'id'. @ ?sheet=Main&cell=B2",
                "Found non-unique value 'X1' for table property 'id'. @ ?sheet=Main&cell=B7",
                "Incorrect value 'bad id!' for property 'ID' @ ?sheet=Main&cell=B12"), messagesOf(SRC));
    }

    @Test
    void checksTestTablesTogetherWithRules() {
        assertEquals(List.of("Found non-unique value 'Same' for table property 'name'. @ ?sheet=Main&cell=B2",
                "Found non-unique value 'Same' for table property 'name'. @ ?sheet=Main&cell=B7",
                "Property 'name' was deprecated. Please remove it. @ ?sheet=Main&cell=B2",
                "Property 'name' was deprecated. Please remove it. @ ?sheet=Main&cell=B7"),
                messagesOf(TEST_TABLE_SRC));
    }

    private static List<String> messagesOf(String source) {
        return new RulesEngineFactory<>(source).getCompiledOpenClass()
                .getAllMessages()
                .stream()
                .filter(m -> !m.getSummary().startsWith("Method "))
                .map(m -> m.getSummary() + " @ " + m.getSourceLocation()
                        .substring(m.getSourceLocation().indexOf('?')))
                .sorted()
                .toList();
    }
}
