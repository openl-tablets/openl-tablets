package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.impl.IdentifierNode;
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
}
