package org.openl.rules.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.types.IOpenMethod;

class DefaultRulesRuntimeContextTest {

    @Test
    void testClone() throws CloneNotSupportedException {
        final var requestDate = new Date();
        final var currentDate = new Date();
        final var lob = "UL";

        final var original = new DefaultRulesRuntimeContext();
        original.setCurrentDate(currentDate);
        original.setRequestDate(requestDate);

        final var cloned = (DefaultRulesRuntimeContext) original.clone();
        assertNotSame(original, cloned);
        assertSame(currentDate, original.getCurrentDate());
        assertSame(currentDate, original.getValue("currentDate"));
        assertSame(currentDate, cloned.getCurrentDate());
        assertSame(currentDate, cloned.getValue("currentDate"));
        assertSame(requestDate, original.getRequestDate());
        assertSame(requestDate, original.getValue("requestDate"));
        assertSame(requestDate, cloned.getRequestDate());
        assertSame(requestDate, cloned.getValue("requestDate"));
        assertEquals(original.toString(), cloned.toString());

        original.setLob(lob);
        assertSame(lob, original.getLob());
        assertSame(lob, original.getValue("lob"));
        assertNotEquals(original.toString(), cloned.toString());
        assertNull(cloned.getLob());
        assertNull(cloned.getValue("lob"));
    }

    @Test
    void keepsAnAttributeAProjectDeclares() throws Exception {
        var context = new DefaultRulesRuntimeContext();

        context.setValue("channel", "WEB");

        assertEquals("WEB", context.getValue("channel"));
        assertEquals("WEB", context.clone().getValue("channel"));

        context.setValue("channel", null);

        assertNull(context.getValue("channel"));
    }

    @Test
    void aCloneKeepsTheMethodsItDispatchesToApart() throws Exception {
        var dispatcher = mock(OpenMethodDispatcher.class);
        var method = mock(IOpenMethod.class);
        var original = new DefaultRulesRuntimeContext();
        original.putMethodForOpenMethodDispatcher(dispatcher, method);

        var cloned = (DefaultRulesRuntimeContext) original.clone();
        var other = mock(OpenMethodDispatcher.class);
        cloned.putMethodForOpenMethodDispatcher(other, method);

        assertSame(method, original.getMethodForOpenMethodDispatcher(dispatcher));
        assertNull(original.getMethodForOpenMethodDispatcher(other));
        assertSame(method, cloned.getMethodForOpenMethodDispatcher(other));
    }

    @Test
    void keepsTheMethodsThreadsDispatchToAtOnce() throws Exception {
        var threads = 8;
        var perThread = 500;
        var context = new DefaultRulesRuntimeContext();
        var method = mock(IOpenMethod.class);
        var dispatchers = new ArrayList<OpenMethodDispatcher>();
        for (var i = 0; i < threads * perThread; i++) {
            dispatchers.add(mock(OpenMethodDispatcher.class));
        }
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(threads)) {
            var futures = new ArrayList<Future<?>>();
            for (var t = 0; t < threads; t++) {
                var part = dispatchers.subList(t * perThread, (t + 1) * perThread);
                futures.add(executor.submit(() -> {
                    start.await();
                    part.forEach(d -> context.putMethodForOpenMethodDispatcher(d, method));
                    return null;
                }));
            }
            start.countDown();
            for (var future : futures) {
                future.get();
            }
        }

        for (var dispatcher : dispatchers) {
            assertSame(method, context.getMethodForOpenMethodDispatcher(dispatcher));
        }
    }
}
