package org.openl.rules.convertor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;

import org.openl.types.java.JavaOpenClass;

class ObjectToDataOpenCastConvertorTest {

    @Test
    void convertsTheValuesOfConcurrentCalls() throws Exception {
        var convertor = new ObjectToDataOpenCastConvertor();
        var conversions = new ArrayList<Callable<Object>>();
        for (var i = 0; i < 200; i++) {
            var value = i;
            conversions.add(() -> convertor.convert(value, JavaOpenClass.getOpenClass(Long.class)));
        }
        try (var executor = Executors.newFixedThreadPool(8)) {
            var results = executor.invokeAll(conversions);
            for (var i = 0; i < results.size(); i++) {
                assertEquals((long) i, results.get(i).get());
            }
        }
    }

    @Test
    void keepsAValueOfTheTypeAndRejectsAnInconvertibleOne() {
        var convertor = new ObjectToDataOpenCastConvertor();
        var text = "text";
        var inconvertible = new Object();

        assertSame(text, convertor.convert(text, JavaOpenClass.STRING));
        assertNull(convertor.convert(null, JavaOpenClass.getOpenClass(Long.class)));
        assertEquals(0, convertor.convert(null, JavaOpenClass.INT));
        assertThrows(ClassCastException.class, () -> convertor.convert(inconvertible, JavaOpenClass.INT));
    }
}
