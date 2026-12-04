package org.openl.rules.binding;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.java.JavaOpenClass;

class RulePropertiesOpenClassTest {

    private static final PropertyDefinitions OWN = PropertyDefinitions.of(PropertyModelLoader
        .load(List.of(PropertyModel.builtIn()), Map.of("channel.properties", "WEB=Web\nAGENT=Agent\n")));

    @Test
    void builtInPropertiesAreReadAsTableProperties() {
        assertSame(JavaOpenClass.getOpenClass(TableProperties.class),
            RulePropertiesOpenClass.of(PropertyDefinitions.builtIn()));
    }

    @Test
    void propertyOfAProjectIsAFieldRulesOnlyRead() {
        var type = RulePropertiesOpenClass.of(OWN);
        var tableProperties = new org.openl.rules.table.properties.TableProperties();
        tableProperties.useDefinitions(OWN);
        tableProperties.setPropertyValue("channel", new String[]{ "WEB" });
        tableProperties.setLob("auto");
        var properties = new TablePropertiesImpl(tableProperties);
        var channel = type.getField("channel");

        assertArrayEquals(new String[]{ "WEB" }, (String[]) channel.get(properties, null));
        assertEquals(String[].class, channel.getType().getInstanceClass());
        assertSame(type, channel.getDeclaringClass());
        assertFalse(channel.isWritable());
        channel.set(properties, new String[]{ "AGENT" }, null);
        assertArrayEquals(new String[]{ "WEB" }, (String[]) channel.get(properties, null));
        assertNull(channel.get(null, null));
        assertArrayEquals(new String[]{ "auto" }, (String[]) type.getField("lob").get(properties, null));
        assertSame(type, type.getArrayType(1).getComponentClass());
    }
}
