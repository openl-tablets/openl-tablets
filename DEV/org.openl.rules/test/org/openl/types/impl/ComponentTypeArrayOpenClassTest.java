package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.generated.packA.MyType;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;

class ComponentTypeArrayOpenClassTest {

    private IOpenClass from;
    private IOpenClass to;

    @BeforeEach
    void setUp() {
        from = new ComponentTypeArrayOpenClass(new JavaOpenClass(MyType.class));
    }

    @Test
    void testEquals_componentClassWithDiffPackages() {
        to = new ComponentTypeArrayOpenClass(new JavaOpenClass(org.openl.generated.packB.MyType.class));
        assertNotEquals(from, to);
    }

    @Test
    void testEquals_componentClassWithSamePackages() {
        to = new ComponentTypeArrayOpenClass(new JavaOpenClass(MyType.class));
        assertEquals(from, to);
    }

    @Test
    void testIsAssignableFromNullOpenClass() {
        to = new ComponentTypeArrayOpenClass(new JavaOpenClass(MyType.class));
        assertFalse(to.isAssignableFrom(NullOpenClass.the));
    }

    @Test
    void test_toString() {
        assertEquals("[Lorg.openl.generated.packA.MyType;", from.toString());
    }

    @Test
    void componentClassIsRequired() {
        assertThrows(NullPointerException.class, () -> new ComponentTypeArrayOpenClass(null));
    }

    @Test
    void componentWithoutJavaClassAnswersNothingAsItsInstance() {
        var noJavaClass = new ComponentTypeArrayOpenClass(NullOpenClass.the);
        assertNull(noJavaClass.getInstanceClass());
        assertFalse(noJavaClass.isInstance(new Object[0]));
        assertFalse(noJavaClass.isAssignableFrom(JavaOpenClass.STRING));
    }

    @Test
    void theLengthIsTheOnlyOwnFieldAndIsShared() {
        var length = from.getField("length");

        // every type has the field with its Java class
        assertEquals(Set.of("class", "length"),
                from.getFields().stream().map(IOpenField::getName).collect(Collectors.toSet()));
        assertEquals(2, length.get(new MyType[2], null));
        assertEquals(0, length.get(null, null));
        assertNull(from.getField("size"));
        assertNull(from.getField(null));
        assertSame(length, new ComponentTypeArrayOpenClass(from).getField("length"));
    }

    @Test
    void theJavaNameOfAnArrayOfArraysHasNoSeparators() {
        assertEquals("[[Lorg.openl.generated.packA.MyType;", new ComponentTypeArrayOpenClass(from).getJavaName());
    }
}
