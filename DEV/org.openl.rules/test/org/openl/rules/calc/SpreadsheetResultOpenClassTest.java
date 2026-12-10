package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;

import org.openl.types.IOpenField;
import org.openl.types.java.JavaOpenClass;

class SpreadsheetResultOpenClassTest {

    /** The type without a module is shared by all modules, so several compilations look its fields up at once. */
    @Test
    void sharedTypeGivesOneFieldOfEachNameToConcurrentLookups() throws Exception {
        var type = new SpreadsheetResultOpenClass(SpreadsheetResult.class);
        var lookups = new ArrayList<Callable<IOpenField>>();
        for (var i = 0; i < 2000; i++) {
            var name = "$Value$Step" + i % 100;
            lookups.add(() -> type.getField(name, true));
        }
        try (var executor = Executors.newFixedThreadPool(8)) {
            for (var future : executor.invokeAll(lookups)) {
                future.get();
            }
        }

        var field = type.getField("$Value$Step7", true);
        assertEquals("$Value$Step7", field.getName());
        assertSame(JavaOpenClass.OBJECT, field.getType());
        assertSame(field, type.getField("$Value$Step7", true));
        assertSame(type.getField("$value$STEP7", false), type.getField("$Value$Step7", false));
        assertNull(type.getField("missing", true));
    }
}
