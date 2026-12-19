package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A table of several return columns gives the first result that is not empty, and calculates no return column after
 * the one that gave it (EPBDS-9298).
 *
 * @author Yury Molchan
 */
class SeveralReturnColumnsTest {

    public interface Rules {
        Integer rules(Integer a);

        Integer smart(Integer a);
    }

    private static Rules rules;

    @BeforeAll
    static void compile(@TempDir Path project) throws IOException {
        Files.writeString(project.resolve("rules.md"), """
            ---
            table: Rules Integer rules(Integer a)
            ---

            | C1         | RET1      | RET2                                      |
            |------------|-----------|-------------------------------------------|
            | a == value | first     | org.openl.rules.dt.FormulaCalls.count(second) |
            | Integer value | Integer first | Integer second                     |
            | A          | First     | Second                                    |
            | 1          | 10        | 100                                       |
            | 2          |           | 200                                       |
            | 2          | 20        | 201                                       |
            | 3          |           | 300                                       |
            | 3          |           |                                           |
            """);
        Files.writeString(project.resolve("smart.md"), """
            ---
            table: SmartRules Integer smart(Integer a)
            ---

            | A | Result 1 | Result 2                                         |
            |---|----------|--------------------------------------------------|
            | 1 | 10       | `= org.openl.rules.dt.FormulaCalls.count(100)`   |
            | 2 |          | `= org.openl.rules.dt.FormulaCalls.count(200)`   |
            | 2 | 20       | `= org.openl.rules.dt.FormulaCalls.count(201)`   |
            """);
        rules = new RulesEngineFactory<>(project.toString(), Rules.class).newEngineInstance();
    }

    @BeforeEach
    void resetCalls() {
        FormulaCalls.CALLS.set(0);
    }

    @Test
    void theSecondColumnIsNotCalculatedWhenTheFirstOneReturns() {
        assertEquals(10, rules.rules(1));
        assertEquals(0, FormulaCalls.CALLS.get());
    }

    @Test
    void theFirstColumnOfALaterRuleWinsOverTheSecondColumnOfAnEarlierOne() {
        assertEquals(20, rules.rules(2));
        assertEquals(0, FormulaCalls.CALLS.get());
    }

    @Test
    void theSecondColumnIsCalculatedUntilItReturnsWhenTheFirstOneIsEmpty() {
        assertEquals(300, rules.rules(3));
        assertEquals(1, FormulaCalls.CALLS.get());
    }

    @Test
    void aSmartRulesTableCalculatesNoColumnAfterTheOneThatReturned() {
        assertEquals(10, rules.smart(1));
        assertEquals(20, rules.smart(2));
        assertEquals(0, FormulaCalls.CALLS.get());
    }
}
