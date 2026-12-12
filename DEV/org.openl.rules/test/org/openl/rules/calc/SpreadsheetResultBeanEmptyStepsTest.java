package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * The bean of a Spreadsheet result keeps the empty steps empty, whatever their type is.
 *
 * @author Yury Molchan
 */
class SpreadsheetResultBeanEmptyStepsTest {

    @TempDir
    Path project;

    @Test
    void emptyStepsOfADatatypeAndOfANumberStayEmptyInTheBean() throws Exception {
        Files.writeString(project.resolve("policy.md"), """
            ---
            table: Datatype Policy
            ---

            | Type   | Name   |
            |--------|--------|
            | String | number |
            """);
        Files.writeString(project.resolve("calc.md"), """
            ---
            table: Spreadsheet SpreadsheetResult calc(Double a, Double b, Policy p)
            ---

            | Step   | Formula |
            |--------|---------|
            | Given  | = a     |
            | Absent | = b     |
            | Policy | = p     |
            """);
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        var rules = factory.newEngineInstance();
        var policy = rules.getClass().getClassLoader().loadClass("org.openl.generated.beans.Policy");
        var result = (SpreadsheetResult) rules.getClass()
                .getMethod("calc", Double.class, Double.class, policy)
                .invoke(rules, 1.5, null, null);

        var bean = result.getCustomSpreadsheetResultOpenClass().createBean(result, null);

        assertEquals(1.5, bean.getClass().getMethod("getGiven").invoke(bean));
        assertNull(bean.getClass().getMethod("getAbsent").invoke(bean));
        assertNull(bean.getClass().getMethod("getPolicy").invoke(bean));
    }
}
