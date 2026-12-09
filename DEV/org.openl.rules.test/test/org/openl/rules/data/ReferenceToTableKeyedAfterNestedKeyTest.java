package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Array;

import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A reference into a Data table whose first column is the key of a nested level. The first field of the table keys
 * it, whatever column the reference is written in.
 */
class ReferenceToTableKeyedAfterNestedKeyTest {

    private static final String WORKBOOK =
            "test-resources/functionality/DataTables_ReferenceToTableKeyedAfterNestedKey.xlsx";

    @Test
    void findsRowsByTheFirstField() throws Exception {
        var compiled = new RulesEngineFactory<>(WORKBOOK).getCompiledOpenClass();
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());

        var module = (XlsModuleOpenClass) compiled.getOpenClassWithErrors();
        var holders = module.getDataBase().getTable("holders");
        var policyField = holders.getDataModel().getType().getField("policy");
        var nameField = policyField.getType().getField("name");
        var env = new SimpleRuntimeEnv();
        var data = holders.getDataArray();

        assertEquals("P1", nameField.get(policyField.get(Array.get(data, 0), env), env));
        assertEquals("P2", nameField.get(policyField.get(Array.get(data, 1), env), env));
    }
}
