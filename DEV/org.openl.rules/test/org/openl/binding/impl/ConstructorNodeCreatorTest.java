package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.binding.IBoundNode;
import org.openl.util.text.AbsolutePosition;
import org.openl.util.text.TextInterval;

class ConstructorNodeCreatorTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "new Foo(1)|Foo",
            "new Foo (1)|Foo",
            "new   Foo  (1)|Foo",
            "new Foo|Foo",
    })
    void coversTheTypeName(String source, String expected) {
        var methodBoundNode = mock(MethodBoundNode.class, RETURNS_DEEP_STUBS);
        when(methodBoundNode.getSyntaxNode().getSourceLocation())
                .thenReturn(new TextInterval(new AbsolutePosition(0), new AbsolutePosition(source.length() - 1)));
        var boundNode = mock(IBoundNode.class, withSettings().extraInterfaces(ConstructorNode.class));
        when(((ConstructorNode) boundNode).getConstructor()).thenReturn(methodBoundNode);

        var usage = ConstructorNodeCreator.getInstance().create(boundNode, source, 10).orElseThrow();

        assertEquals(expected, source.substring(usage.getStart() - 10, usage.getEnd() - 10));
    }

    @Test
    void findsNoUsageOfAConstructorWithoutALocation() {
        var methodBoundNode = mock(MethodBoundNode.class, RETURNS_DEEP_STUBS);
        when(methodBoundNode.getSyntaxNode().getSourceLocation()).thenReturn(null);
        var boundNode = mock(IBoundNode.class, withSettings().extraInterfaces(ConstructorNode.class));
        when(((ConstructorNode) boundNode).getConstructor()).thenReturn(methodBoundNode);

        assertTrue(ConstructorNodeCreator.getInstance().create(boundNode, "new Foo(1)", 0).isEmpty());
    }
}
