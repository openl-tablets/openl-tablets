package org.openl.rules.dt.element;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.DTScale;
import org.openl.rules.dt.storage.IStorage;
import org.openl.rules.dt.storage.StorageFactory;
import org.openl.types.impl.CompositeMethod;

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

    private static IStorage storage(Object... values) {
        var builder = StorageFactory.makeStorageBuilder(values.length, new DTScale(0, 0).getVScale());
        for (var i = 0; i < values.length; i++) {
            builder.writeObject(values[i], i);
        }
        return builder.optimizeAndBuild();
    }
}
