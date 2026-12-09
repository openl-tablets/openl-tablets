package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;

import org.junit.jupiter.api.Test;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.java.JavaOpenClass;

class AOpenClassTest {

    @Test
    void superclass_methods_mustBePresent_whenInheritorDoesNotHaveMethods() {
        AOpenClass openClass = JavaOpenClass.getOpenClass(B.class);
        Collection<IOpenMethod> methods = openClass.getMethods();
        assertNotNull(methods);
        assertFalse(methods.isEmpty());
        assertNotNull(findMethod(methods, "foo"));
        assertNotNull(findMethod(methods, "bar"));

        openClass = JavaOpenClass.getOpenClass(C.class);
        methods = openClass.getMethods();
        assertNotNull(methods);
        assertFalse(methods.isEmpty());
        assertNotNull(findMethod(methods, "foo"));
        assertNotNull(findMethod(methods, "bar"));
        assertNull(findMethod(methods, "getC"));
    }

    @Test
    void getMethods_rebuildsTheList_whenTheNameMapIsAlreadyRebuilt() throws Exception {
        var openClass = new DummyDynamicClass("test");
        assertTrue(openClass.getMethods().isEmpty());
        openClass.addMethod(JavaOpenClass.STRING.getMethod("length", IOpenClass.EMPTY));
        // Another thread rebuilds the name map between the two flags invalidateInternalData() raises
        var flag = AOpenClass.class.getDeclaredField("allMethodNamesMapInvalidated");
        flag.setAccessible(true);
        flag.setBoolean(openClass, false);

        assertNotNull(findMethod(openClass.getMethods(), "length"));
    }

    private static IOpenMethod findMethod(Collection<IOpenMethod> methods, String name) {
        for (IOpenMethod method : methods) {
            if (name.equals(method.getName())) {
                return method;
            }
        }
        return null;
    }

    private static class A {

        public void foo() {
            // The method only has to exist for the test.
        }

        public void bar() {
            // The method only has to exist for the test.
        }

    }

    public static class B extends A {
    }

    public static class C extends A {

        // The test inspects the methods the class declares, so this one must exist.
        @SuppressWarnings("java:S1144")
        private void getC() {
            // The method only has to exist for the test.
        }

    }

}
