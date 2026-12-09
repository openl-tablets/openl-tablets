package org.openl.rules.tbasic.runtime.operations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.tbasic.runtime.TBasicContextHolderEnv;
import org.openl.types.impl.DelegatedDynamicObject;
import org.openl.types.impl.DynamicObject;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleVM;

/**
 * @author Yury Molchan
 */
class DeclareIteratorOperationTest {

    @Test
    void iteratesAnArrayOfObjects() {
        assertEquals(List.of("a", "b"), elements(new String[]{"a", "b"}));
    }

    @Test
    void iteratesAnArrayOfPrimitives() {
        assertEquals(List.of(1, 2, 3), elements(new int[]{1, 2, 3}));
        assertEquals(List.of(1.5), elements(new double[]{1.5}));
    }

    private static ArrayList<Object> elements(Object array) {
        var target = new DelegatedDynamicObject(JavaOpenClass.OBJECT, new DynamicObject(JavaOpenClass.OBJECT));
        var environment = new TBasicContextHolderEnv(new SimpleVM().getRuntimeEnv(), target, new Object[0], null);

        var result = new DeclareIteratorOperation("label", "el").execute(environment, array);

        var elements = new ArrayList<>();
        ((Iterator<?>) result.getValue()).forEachRemaining(elements::add);
        return elements;
    }
}
