package org.openl.rules.dt.element;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.dt.DTScale;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.storage.IStorage;
import org.openl.rules.dt.storage.StorageFactory;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * @author Yury Molchan
 */
class FunctionalRowTest {

    @Test
    void removesTheDebugInformationOfTheFormulasOnly() {
        var formula = mock(CompositeMethod.class);
        var plain = spy(storage("a", null, "b"));
        var row = mock(FunctionalRow.class, CALLS_REAL_METHODS);
        row.storage = new IStorage[]{plain, storage("a", formula, 5)};

        row.removeDebugInformation();

        verify(formula).removeDebugInformation();
        verify(plain, never()).getValue(anyInt());
        assertEquals("b", row.getStorageValue(0, 2));
    }

    @Test
    void aRowWithoutValuesHasNoDebugInformationToRemove() {
        var row = mock(FunctionalRow.class, CALLS_REAL_METHODS);

        row.removeDebugInformation();

        assertNull(row.getStorageValue(0, 0));
    }

    @Test
    void onlyAReadOnlyConditionSharesTheStoredDates(@TempDir Path project) throws IOException {
        var lookup = datesCondition(project,
                "length(days) > 0 && !isEmpty(days) && isNotEmpty(days) && contains(days, day) && day != null");
        var env = new SimpleRuntimeEnv();
        var params = new Object[]{new Date(0)};
        var values = new Object[1];
        lookup.loadValues(values, 0, 0, null, params, env);
        assertSame(lookup.getParamValue(0, 0), values[0]);

        // A formula in another column can change the parameter it reads through $C1.days.
        var exposed = (Date[]) lookup.loadValue(0, 0, null, params, env);
        assertNotSame(((Date[]) values[0])[0], exposed[0]);

        var changing = datesCondition(project, "days[0].setTime(0L); contains(days, day)");
        changing.loadValues(values, 0, 0, null, params, env);
        var stored = (Date[]) changing.getParamValue(0, 0);
        assertNotSame(stored[0], ((Date[]) values[0])[0]);
    }

    private static ICondition datesCondition(Path project, String expression) throws IOException {
        Files.writeString(project.resolve("find.md"), """
            ---
            table: Rules Integer find(Date day)
            ---

            | C1                     | RET1           |
            |------------------------|----------------|
            | `%s`                   | answer         |
            | Date[] days            | Integer answer |
            | Days                   | Answer         |
            | 01/01/2026, 12/25/2026 | 1              |
            """.formatted(expression));
        var module = new RulesEngineFactory<>(project.toString()).getCompiledOpenClass().getOpenClass();
        var table = (DecisionTable) module.getMethod("find", new IOpenClass[]{JavaOpenClass.getOpenClass(Date.class)});
        return table.getCondition(0);
    }

    private static IStorage storage(Object... values) {
        var builder = StorageFactory.makeStorageBuilder(values.length, new DTScale(0, 0).getVScale());
        for (var i = 0; i < values.length; i++) {
            builder.writeObject(values[i], i);
        }
        return builder.optimizeAndBuild();
    }
}
