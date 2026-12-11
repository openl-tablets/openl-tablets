package org.openl.excel.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import org.openl.message.OpenLMessage;
import org.openl.rules.BaseOpenlBuilderHelper;

/**
 * Checks that a warning about a row of an Environment table marks the cell that names the row.
 *
 * @author Yury Molchan
 */
class EnvironmentTableWarningsTest extends BaseOpenlBuilderHelper {

    EnvironmentTableWarningsTest() {
        super("test/rules/EnvironmentWarnings.xlsx");
    }

    @Test
    void marksTheKeywordCell() {
        Map<String, String> locations = getCompiledOpenClass().getAllMessages()
                .stream()
                .collect(Collectors.toMap(OpenLMessage::getSummary,
                        m -> m.getSourceLocation().substring(m.getSourceLocation().indexOf('?'))));
        assertEquals(Map.of("Properties are not supported in an Environment table and are ignored.",
                "?sheet=Main&range=A2:A3",
                "Unrecognized keyword 'nonsense' in an Environment table is ignored.",
                "?sheet=Main&cell=A4"), locations);
    }
}
