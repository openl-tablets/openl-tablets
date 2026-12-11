package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.types.impl.OpenMethodHeader;

class PreBinderMethodsTest {

    @Test
    void findsTheBindersOfANameInTheOrderTheyWerePut() {
        var methods = new PreBinderMethods();
        var first = binder("calc");
        var other = binder("other");
        var second = binder("calc");
        methods.put(first.getHeader(), first);
        methods.put(other.getHeader(), other);
        methods.put(second.getHeader(), second);

        assertEquals(List.of(first, second), methods.findByMethodName("calc"));
        assertEquals(List.of(other), methods.findByMethodName("other"));
        assertEquals(List.of(), methods.findByMethodName("absent"));
    }

    @Test
    void aBinderPutAgainKeepsItsPlace() {
        var methods = new PreBinderMethods();
        var first = binder("calc");
        var second = binder("calc");
        methods.put(first.getHeader(), first);
        methods.put(second.getHeader(), second);
        var replacement = binder("calc");

        methods.put(first.getHeader(), replacement);

        assertEquals(List.of(replacement, second), methods.findByMethodName("calc"));
    }

    @Test
    void aRemovedBinderIsNotFound() {
        var methods = new PreBinderMethods();
        var first = binder("calc");
        var second = binder("calc");
        methods.put(first.getHeader(), first);
        methods.put(second.getHeader(), second);

        methods.remove(first.getHeader());
        assertEquals(List.of(second), methods.findByMethodName("calc"));

        methods.remove(second.getHeader());
        methods.remove(second.getHeader());
        assertEquals(List.of(), methods.findByMethodName("calc"));
    }

    @Test
    void aBinderOfAnotherNamePutForAHeaderIsFoundByItsNameOnly() {
        var methods = new PreBinderMethods();
        var first = binder("calc");
        methods.put(first.getHeader(), first);
        var renamed = binder("renamed");

        methods.put(first.getHeader(), renamed);

        assertEquals(List.of(), methods.findByMethodName("calc"));
        assertEquals(List.of(renamed), methods.findByMethodName("renamed"));
    }

    private static RecursiveOpenMethodPreBinder binder(String name) {
        var binder = mock(RecursiveOpenMethodPreBinder.class);
        var header = mock(OpenMethodHeader.class);
        when(binder.getName()).thenReturn(name);
        when(binder.getHeader()).thenReturn(header);
        return binder;
    }
}
