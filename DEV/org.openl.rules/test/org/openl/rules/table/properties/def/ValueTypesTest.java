package org.openl.rules.table.properties.def;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.context.ContextAttributes;
import org.openl.rules.enumeration.CountriesEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.impl.DomainOpenClass;

class ValueTypesTest {

    private static final PropertyModel OWN = model();

    private static PropertyModel model() {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "WEB=Web\nAGENT=Agent\n");
        files.put("tier.properties", "@is=tier\nGOLD=Gold\nSILVER=Silver\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n");
        return PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
    }

    @Test
    void listOfAProjectGivesATypeNamedAfterItsDimension() {
        var types = ValueTypes.of(OWN);

        assertTrue(types.keySet().containsAll(List.of("Channel", "Tier")));
        assertEquals(String.class, types.get("Channel").getInstanceClass());
        assertArrayEquals(new String[]{ "WEB", "AGENT" }, DomainOpenClass.vocabularyValues(types.get("Channel")));
        assertEquals("Channel", ValueTypes.name(OWN.dimension("channel")));
    }

    @Test
    void builtInListIsNamedAfterItsDimensionAndKeepsItsEnum() {
        var types = ValueTypes.of(PropertyModel.builtIn());

        assertEquals(List.of("CaRegion", "CaProvince", "Country", "Region", "Currency", "Lang", "Origin", "UsRegion",
            "UsState"), List.copyOf(types.keySet()));
        assertEquals(UsStatesEnum.class, types.get("UsState").getInstanceClass());
        assertEquals(CountriesEnum.class, PropertyDefinitions.builtIn().valueType("Country").getInstanceClass());
        assertNull(PropertyDefinitions.builtIn().valueType("CountriesEnum"));
    }

    @Test
    void freeValuesGiveNoType() {
        assertNull(ValueTypes.of(OWN.dimension("lob")));
        assertNull(ValueTypes.of(OWN.dimension("age")));
        assertNull(ValueTypes.of(OWN.dimension("currentDate")));
    }

    @Test
    void propertyTakesTheValueTypeOfItsDimension() {
        var definitions = PropertyDefinitions.of(OWN);

        assertEquals("Channel[]", definitions.byName("channel").getType().getName());
        assertEquals(String[].class, definitions.byName("channel").getType().getInstanceClass());
        assertEquals("Tier", definitions.byName("tier").getType().getName());
        assertNotNull(definitions.valueType("Channel"));
        assertNull(definitions.valueType("channel"));
        assertNull(PropertyDefinitions.builtIn().valueType("Channel"));
    }

    @Test
    void attributeOfTheContextTakesTheValueTypeOfItsDimension() {
        var context = ContextAttributes.openClass(OWN);

        assertEquals("Channel", context.getField("channel").getType().getName());
        assertEquals(Integer.class, context.getField("age").getType().getInstanceClass());
        assertSame(String.class, ContextAttributes.types(OWN).get("channel").getInstanceClass());
    }
}
