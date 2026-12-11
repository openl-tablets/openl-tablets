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

    @Test
    void marksTheCellOfTheProperty() {
        var messages = new RulesEngineFactory<>(SRC).getCompiledOpenClass()
                .getAllMessages()
                .stream()
                .filter(m -> !m.getSummary().startsWith("Method "))
                .map(m -> m.getSummary() + " @ " + m.getSourceLocation()
                        .substring(m.getSourceLocation().indexOf('?')))
                .sorted()
                .toList();
        assertEquals(List.of("Found non-unique value 'X1' for table property 'id'. @ ?sheet=Main&cell=B2",
                "Found non-unique value 'X1' for table property 'id'. @ ?sheet=Main&cell=B7",
                "Incorrect value 'bad id!' for property 'ID' @ ?sheet=Main&cell=B12"), messages);
    }
}
