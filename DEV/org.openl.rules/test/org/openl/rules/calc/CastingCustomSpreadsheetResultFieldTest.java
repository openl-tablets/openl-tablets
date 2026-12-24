package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.rules.binding.RecursiveSpreadsheetMethodPreBindingException;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class CastingCustomSpreadsheetResultFieldTest {

    private final XlsModuleOpenClass module = module();

    private static XlsModuleOpenClass module() {
        var module = mock(XlsModuleOpenClass.class);
        when(module.getRulesModuleBindingContext()).thenReturn(mock(RulesModuleBindingContext.class));
        return module;
    }

    /** The type of the results of a table of the module. */
    private CustomSpreadsheetResultOpenClass table(String name) {
        var type = mock(CustomSpreadsheetResultOpenClass.class);
        when(type.getName()).thenReturn(name);
        when(type.getModule()).thenReturn(module);
        return type;
    }

    /** A cell of the given type that a table declares. */
    private static IOpenField cell(IOpenClass table, IOpenClass type) {
        var cell = mock(IOpenField.class);
        when(cell.getDeclaringClass()).thenReturn(table);
        when(cell.getType()).thenReturn(type);
        return cell;
    }

    private static CastingCustomSpreadsheetResultField merge(IOpenClass owner, IOpenField first, IOpenField second) {
        return new CastingCustomSpreadsheetResultField(owner, "Total", first, second);
    }

    @Test
    void namesTheTablesOfTheCellsInTheOrderTheyAreMerged() {
        var owner = table("Combined");
        var a = table("A");
        var b = table("B");
        var c = table("C");

        var oneByOne = merge(owner, merge(owner, cell(a, JavaOpenClass.DOUBLE), cell(b, JavaOpenClass.DOUBLE)),
                cell(c, JavaOpenClass.DOUBLE));
        var mergedOnes = merge(owner, cell(a, JavaOpenClass.DOUBLE),
                merge(table("Other"), cell(b, JavaOpenClass.DOUBLE), cell(c, JavaOpenClass.DOUBLE)));

        assertArrayEquals(new IOpenClass[]{a, b, c}, oneByOne.getDeclaringClasses());
        assertArrayEquals(new IOpenClass[]{a, b, c}, mergedOnes.getDeclaringClasses());
        assertNotSame(oneByOne.getDeclaringClasses(), oneByOne.getDeclaringClasses());
    }

    @Test
    void leavesOutACellOfATableNamedAlready() {
        var owner = table("Combined");
        var a = table("A");
        var b = table("B");
        var ofOwner = new CustomSpreadsheetResultField(owner, "Total", JavaOpenClass.DOUBLE);
        var merged = merge(owner, cell(a, JavaOpenClass.DOUBLE), cell(b, JavaOpenClass.DOUBLE));

        assertArrayEquals(new IOpenClass[]{a}, merge(owner, cell(a, JavaOpenClass.DOUBLE),
                cell(a, JavaOpenClass.DOUBLE)).getDeclaringClasses());
        // The cell the type keeps itself names the type, so a merged cell of the type adds nothing to it
        assertArrayEquals(new IOpenClass[]{owner}, merge(owner, ofOwner, merged).getDeclaringClasses());
        assertArrayEquals(new IOpenClass[]{a, b, owner}, merge(owner, merged, ofOwner).getDeclaringClasses());
        // A cell merged with itself is named once for each part, as its tables are not the type it belongs to
        assertArrayEquals(new IOpenClass[]{a, b, a, b}, merge(owner, merged, merged).getDeclaringClasses());
    }

    @Test
    void takesTheTypeTheCellsShareAndAsksEachCellOnce() {
        var owner = table("Combined");
        var first = cell(table("A"), JavaOpenClass.DOUBLE);
        var second = cell(table("B"), JavaOpenClass.DOUBLE);
        var merged = merge(owner, merge(owner, first, second), cell(table("C"), JavaOpenClass.DOUBLE));

        assertSame(JavaOpenClass.DOUBLE, merged.getType());
        assertSame(JavaOpenClass.DOUBLE, merged.getType());

        verify(first, times(1)).getType();
        verify(second, times(1)).getType();
    }

    @Test
    void takesTheKnownTypesOfAMergedCellWithoutAskingItsCellsAgain() {
        var owner = table("Combined");
        var first = spy(new CustomSpreadsheetResultField(table("A"), "Total", JavaOpenClass.DOUBLE));
        var second = spy(new CustomSpreadsheetResultField(table("B"), "Total", JavaOpenClass.DOUBLE));
        var merged = merge(owner, first, second);

        assertSame(JavaOpenClass.DOUBLE, merged.getType());
        assertSame(JavaOpenClass.DOUBLE,
                merge(owner, merged, cell(table("C"), JavaOpenClass.DOUBLE)).getType());
        assertSame(JavaOpenClass.DOUBLE, merge(owner, merged, merged).getType());

        verify(first, times(1)).getType();
        verify(second, times(1)).getType();
    }

    @Test
    void asksAgainForATypeThatWasNotKnownYet() {
        var owner = table("Combined");
        var recursive = mock(IOpenField.class);
        when(recursive.getName()).thenReturn("Total");
        when(recursive.getType()).thenThrow(notKnownYet(), notKnownYet()).thenReturn(JavaOpenClass.DOUBLE);
        var cell = new CustomSpreadsheetResultField(table("A"), recursive);
        var merged = merge(owner, cell, cell);

        assertSame(JavaOpenClass.OBJECT, merged.getType(), "a cell being compiled is an Object for now");
        assertSame(JavaOpenClass.DOUBLE, merge(owner, merged, cell).getType());
    }

    private static RecursiveSpreadsheetMethodPreBindingException notKnownYet() {
        return new RecursiveSpreadsheetMethodPreBindingException("The spreadsheet is being compiled");
    }

    @Test
    void combinesTheResultsOfTheTablesOfTheModule() {
        var owner = table("Combined");
        var a = table("SpreadsheetResultA");
        var b = table("SpreadsheetResultB");
        var combined = table("SpreadsheetResultA & SpreadsheetResultB");
        when(module.buildOrGetCombinedSpreadsheetResult(a, b)).thenReturn(combined);
        when(module.buildOrGetCombinedSpreadsheetResult(b, a)).thenReturn(combined);

        var merged = merge(owner, merge(owner, cell(owner, a), cell(owner, b)), cell(owner, a));

        assertSame(combined, merged.getType());
    }

    @Test
    void mergesThousandsOfCellsOneByOne() {
        var owner = table("Combined");
        var a = table("A");
        // No mock: a mock would keep every call of the thousands made to it
        IOpenField cell = new CustomSpreadsheetResultField(a, "Total", JavaOpenClass.DOUBLE);
        var fromLeft = merge(owner, cell, cell);
        var fromRight = merge(owner, cell, cell);
        for (var i = 0; i < 100_000; i++) {
            fromLeft = merge(owner, fromLeft, cell);
        }
        for (var i = 0; i < 2_000; i++) {
            fromRight = merge(owner, cell, fromRight);
        }

        assertSame(JavaOpenClass.DOUBLE, fromLeft.getType());
        assertSame(JavaOpenClass.DOUBLE, fromRight.getType());
        assertArrayEquals(new IOpenClass[]{a}, fromLeft.getDeclaringClasses());
        // A merged cell belongs to the combining type, which is not among the tables: its tables are named again
        assertEquals(2_001, fromRight.getDeclaringClasses().length);
    }
}
