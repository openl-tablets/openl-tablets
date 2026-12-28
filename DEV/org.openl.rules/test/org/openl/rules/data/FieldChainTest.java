package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;

import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.CollectionElementField;
import org.openl.types.impl.CollectionType;
import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class FieldChainTest {

    private static IOpenField field(String name) {
        var field = mock(IOpenField.class);
        when(field.getName()).thenReturn(name);
        return field;
    }

    private static IdentifierNode token(String text) {
        return new IdentifierNode("identifier", null, text, new StringSourceCodeModule(text, null));
    }

    @Test
    void namesTheChainAndTheObjectThatHoldsItsLastField() {
        var chain = new FieldChain(JavaOpenClass.STRING,
                new IOpenField[]{field("policy"), field("driver"), field("name")});

        assertEquals("policy.driver.name", chain.getName());
        assertEquals("policy.driver", chain.getOwnerPath());
    }

    @Test
    void aChainOfOneFieldHasNoOwnerPath() {
        var chain = new FieldChain(JavaOpenClass.STRING, new IOpenField[]{field("name")});

        assertEquals("name", chain.getName());
        assertNull(chain.getOwnerPath());
    }

    @Test
    void aChainThroughAnElementOfACollectionIsNamedAsItIsWritten() {
        var chain = new FieldChain(JavaOpenClass.STRING,
                new IOpenField[]{field("drivers[0]"), null, field("name")},
                new IdentifierNode[]{token("drivers[0]"), token("name")},
                true);

        assertEquals("drivers[0].name", chain.getName());
        // The links that are not resolved yet have no name in the path
        assertEquals("drivers[0]", chain.getOwnerPath());
    }

    @Test
    void chainsOfTheSameFieldsShareTheirNames() {
        var first = new FieldChain(JavaOpenClass.STRING, new IOpenField[]{field("policy"), field("driver"), field("name")});
        var second = new FieldChain(JavaOpenClass.STRING, new IOpenField[]{field("policy"), field("driver"), field("name")});

        assertSame(first.getName(), second.getName());
        assertSame(first.getOwnerPath(), second.getOwnerPath());
    }

    @Test
    void elementsOfTheSameIndexShareTheirName() {
        var first = new CollectionElementField(field("drivers"), 0, JavaOpenClass.STRING, CollectionType.ARRAY);
        var second = new CollectionElementField(field("drivers"), 0, JavaOpenClass.STRING, CollectionType.ARRAY);

        assertEquals("drivers[0]", first.getName());
        assertSame(first.getName(), second.getName());
    }

    @Test
    void readsTheFieldOfEachElement() {
        var chain = chainOfElements(JavaOpenClass.INT, "abc", null, "de");

        assertEquals(Integer[].class, chain.getType().getInstanceClass());
        assertArrayEquals(new Integer[]{3, null, 2}, (Integer[]) chain.getOrNull("root", null));
    }

    @Test
    void readsTheFieldOfEachElementOfAList() {
        var chain = chainOfElements(JavaOpenClass.INT, List.of("abc", "de"));

        assertArrayEquals(new Integer[]{3, 2}, (Integer[]) chain.get("root", null));
    }

    @Test
    void elementsWithoutAValueAtTheEndAreLeftOut() {
        assertArrayEquals(new Integer[]{3},
                (Integer[]) chainOfElements(JavaOpenClass.INT, "abc", null, null).getOrNull("root", null));
        assertNull(chainOfElements(JavaOpenClass.INT, null, null).getOrNull("root", null));
        assertNull(chainOfElements(JavaOpenClass.INT, new Object[0]).get("root", null));
        assertNull(chainOfElements(JavaOpenClass.INT, (Object) null).getOrNull("root", null));
    }

    @Test
    void aCollectionInACollectionGivesAnArrayOfArrays() {
        var outer = new EachElementField(valueOf("lines", source -> new String[][]{{"abc", "d"}, {}, {"ef"}}),
                JavaOpenClass.getOpenClass(String[].class));
        var inner = new EachElementField(valueOf("words", source -> source), JavaOpenClass.STRING);
        var length = valueOf("length", source -> ((String) source).length());
        when(length.getType()).thenReturn(JavaOpenClass.INT);
        var chain = new FieldChain(JavaOpenClass.STRING, new IOpenField[]{outer, inner, length});

        assertEquals("lines.words.length", chain.getName());
        assertEquals(Integer[][].class, chain.getType().getInstanceClass());
        assertArrayEquals(new Integer[][]{{3, 1}, null, {2}}, (Integer[][]) chain.getOrNull("root", null));
    }

    @Test
    void eachElementOfATestedResultIsOnlyRead() {
        var field = new EachElementField(field("lines"), JavaOpenClass.STRING);

        assertFalse(field.isWritable());
        assertThrows(UnsupportedOperationException.class, () -> field.set("root", "value", null));
    }

    private static FieldChain chainOfElements(IOpenClass type, Object... elements) {
        var isList = elements != null && elements.length == 1 && elements[0] instanceof List<?>;
        var source = isList ? elements[0] : elements;
        var length = valueOf("length", element -> ((String) element).length());
        when(length.getType()).thenReturn(type);
        return new FieldChain(JavaOpenClass.STRING,
                new IOpenField[]{new EachElementField(valueOf("words", root -> source), JavaOpenClass.STRING), length});
    }

    private static IOpenField valueOf(String name, UnaryOperator<Object> value) {
        var field = field(name);
        when(field.get(any(), any())).thenAnswer(call -> value.apply(call.getArgument(0)));
        return field;
    }
}
