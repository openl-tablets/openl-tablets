package org.openl.rules.datatype;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.message.OpenLMessage;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Checks that an error about the parent of a Datatype marks the parent name in the header of the table.
 *
 * @author Yury Molchan
 */
class DatatypeParentErrorsTest {

    // Datatypes extending themselves, each other, a final class, an unknown type and an alias Datatype.
    private static final String SRC = "test/rules/datatype/DatatypeParentErrors.xlsx";

    @Test
    void marksTheParentName() {
        var messages = new RulesEngineFactory<>(SRC).getCompiledOpenClass()
                .getAllMessages()
                .stream()
                .filter(OpenLMessage::isError)
                .map(m -> m.getSummary() + " @ " + m.getSourceLocation()
                        .substring(m.getSourceLocation().indexOf('?')))
                .toList();
        assertEquals(List.of(
                "Circular dependency with respect to inheritance 'S' is detected. @ ?sheet=Main&cell=A1&start=19&end=19",
                "Circular dependency with respect to inheritance 'C2' is detected. @ ?sheet=Main&cell=A4&start=20&end=21",
                "Cannot inherit from final class 'Integer'. @ ?sheet=Main&cell=A10&start=19&end=25",
                "Parent class 'Nope' is not found. @ ?sheet=Main&cell=A13&start=19&end=22",
                "Parent class 'Col' cannot be a domain type. @ ?sheet=Main&cell=A19&start=19&end=21"), messages);
    }
}
