package org.openl.rules.calc.element;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.types.IOpenMethod;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A cell gives the result of its formula, its value, or for an empty cell of a primitive type the default value.
 *
 * @author Yury Molchan
 */
class SpreadsheetCellTest {

    @Test
    void aFormulaCellGivesTheResultOfItsFormula() {
        var method = mock(IOpenMethod.class);
        when(method.invoke(any(), any(), any())).thenReturn(42);
        var cell = cell(SpreadsheetCellType.METHOD, JavaOpenClass.INT);
        cell.setValue(method);

        assertEquals(42, cell.invoke(null, new Object[0], new SimpleRuntimeEnv()));
    }

    @Test
    void aValueOrConstantCellGivesItsValue() {
        var value = cell(SpreadsheetCellType.VALUE, JavaOpenClass.STRING);
        value.setValue("text");
        var constant = cell(SpreadsheetCellType.CONSTANT, JavaOpenClass.INT);
        constant.setValue(7);

        assertEquals("text", value.invoke(null, new Object[0], new SimpleRuntimeEnv()));
        assertEquals(7, constant.invoke(null, new Object[0], new SimpleRuntimeEnv()));
    }

    @Test
    void anEmptyCellGivesTheDefaultValueOfItsPrimitiveTypeOnly() {
        var primitive = cell(SpreadsheetCellType.EMPTY, JavaOpenClass.INT);
        primitive.setValue(0);
        var wrapper = cell(SpreadsheetCellType.EMPTY, JavaOpenClass.getOpenClass(Integer.class));
        wrapper.setValue(0);
        var untyped = cell(SpreadsheetCellType.EMPTY, null);
        untyped.setValue(0);

        assertEquals(0, primitive.invoke(null, new Object[0], new SimpleRuntimeEnv()));
        assertNull(wrapper.invoke(null, new Object[0], new SimpleRuntimeEnv()));
        assertNull(untyped.invoke(null, new Object[0], new SimpleRuntimeEnv()));
    }

    @Test
    void aDescriptionCellGivesNothing() {
        var cell = cell(SpreadsheetCellType.DESCRIPTION, JavaOpenClass.STRING);
        cell.setValue("about");

        assertNull(cell.invoke(null, new Object[0], new SimpleRuntimeEnv()));
    }

    private static SpreadsheetCell cell(SpreadsheetCellType kind, JavaOpenClass type) {
        var cell = new SpreadsheetCell(0, 0, null, kind);
        cell.setType(type);
        return cell;
    }
}
