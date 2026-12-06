package org.openl.rules.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.java.JavaOpenClass;

class ContextAttributesTest {

    private static final PropertyModel OWN = model();

    private static PropertyModel model() {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "WEB=Web\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n");
        files.put("signed.properties", "@type=Date\n@to=signedBefore\n");
        files.put("source.properties", "");
        return PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
    }

    @Test
    void builtInModelGivesTheBuiltInAttributes() {
        assertSame(DefaultRulesRuntimeContext.CONTEXT_PROPERTIES, ContextAttributes.of(PropertyModel.builtIn()));
        var types = ContextAttributes.types(PropertyModel.builtIn());
        assertSame(types, ContextAttributes.types((Map<String, Object>) null));
        assertSame(types, ContextAttributes.types(Map.of()));
        assertEquals(new ArrayList<>(DefaultRulesRuntimeContext.CONTEXT_PROPERTIES.keySet()),
            new ArrayList<>(types.keySet()));
        // The types are kept with the model, while the cache of the Java types may be emptied meanwhile.
        DefaultRulesRuntimeContext.CONTEXT_PROPERTIES
            .forEach((name, type) -> assertEquals(JavaOpenClass.getOpenClass(type), types.get(name), name));
        assertSame(JavaOpenClass.getOpenClass(DefaultRulesRuntimeContext.class),
            ContextAttributes.openClass(PropertyModel.builtIn()));
    }

    @Test
    void dimensionOfAProjectGivesAnAttributeOfItsType() {
        var attributes = ContextAttributes.of(OWN);
        var types = ContextAttributes.types(Map.of(PropertyModel.EXTERNAL_PARAMETER, OWN));

        assertSame(ContextAttributes.types(OWN), types);
        assertEquals("Channel", types.get("channel").getName());
        assertEquals(String.class, types.get("channel").getInstanceClass());
        assertEquals(Integer.class, types.get("age").getInstanceClass());
        assertEquals(new ArrayList<>(attributes.keySet()), new ArrayList<>(types.keySet()));

        assertEquals(String.class, attributes.get("channel"));
        assertEquals(Integer.class, attributes.get("age"));
        assertEquals(Date.class, attributes.get("signed"));
        assertEquals(UsStatesEnum.class, attributes.get("usState"));
        assertFalse(attributes.containsKey("source"), "A label is compared with no call");
        assertFalse(attributes.containsKey("minAge"));
    }

    @Test
    void typeOfTheContextTakesTheAttributesOfAProjectAsFields() {
        var type = ContextAttributes.openClass(OWN);
        var context = new DefaultRulesRuntimeContext();

        type.getField("channel").set(context, "WEB", null);
        type.getField("lob").set(context, "auto", null);

        assertEquals("WEB", context.getValue("channel"));
        assertEquals("WEB", type.getField("channel").get(context, null));
        assertEquals("auto", context.getLob());
        assertTrue(type.getField("channel").isWritable());
        assertSame(type, type.getField("channel").getDeclaringClass());
        assertEquals(Integer.class, type.getField("age").getType().getInstanceClass());
        assertNull(type.getField("source"));
        assertNull(type.getField("channel").get(null, null));
    }
}
