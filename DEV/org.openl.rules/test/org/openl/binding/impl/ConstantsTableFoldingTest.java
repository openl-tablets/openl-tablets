package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.openl.CompiledOpenClass;
import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.TestUtils;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Checks that a value of a Constants table is a constant for the rules that read it: operations on it are computed,
 * and a pattern kept in it is built, when the module compiles.
 *
 * @author Yury Molchan
 */
class ConstantsTableFoldingTest {

    private static CompiledOpenClass compiled;
    private static Object rules;

    @BeforeAll
    static void compile() {
        var factory = new RulesEngineFactory<>("test/rules/constants/Folding");
        compiled = factory.getCompiledOpenClass();
        rules = factory.newEngineInstance();
    }

    @Test
    void rulesGiveTheResultsOfTheirConstants() {
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        assertEquals(1260.0, TestUtils.<Double>invoke(rules, "yearly", 100.0));
        assertEquals(true, TestUtils.invoke(rules, "isCode", "B1010"));
        assertEquals(false, TestUtils.invoke(rules, "isCode", "F1010"));
        assertEquals("1970-01-01", TestUtils.invoke(rules, "day", new GregorianCalendar(1970, Calendar.JANUARY, 1).getTime()));
        assertEquals(new BigDecimal("40.0"), TestUtils.invoke(rules, "fees", new BigDecimal("10")));
        assertEquals(36, TestUtils.<Integer>invoke(rules, "terms", 1));
    }

    /** The warning shows that the operation on two constants of the table was computed when compiled. */
    @Test
    void anOperationOnConstantsOfTheTableIsComputedWhenCompiled() {
        assertEquals(List.of("The expression always fails: / by zero"), summaries(compiled, Severity.WARN));
        assertThrows(RuntimeException.class, () -> TestUtils.invoke(rules, "remainder"));
    }

    @Test
    void anInvalidPatternOfTheTableIsACompilationError() {
        var invalid = new RulesEngineFactory<>("test/rules/constants/Invalid").getCompiledOpenClass();

        assertEquals(
                List.of("Pattern '[a-A]*' of the function 'like' is not valid: Illegal character range.",
                        "Pattern 'yyyy-b' of the function 'toString' is not valid: Illegal pattern character 'b'."),
                summaries(invalid, Severity.ERROR).stream().sorted().toList());
    }

    private static List<String> summaries(CompiledOpenClass module, Severity severity) {
        return module.getAllMessages()
                .stream()
                .filter(message -> message.getSeverity() == severity)
                .map(OpenLMessage::getSummary)
                .distinct()
                .toList();
    }
}
