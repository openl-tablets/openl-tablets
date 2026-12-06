package org.openl.rules.table.properties.def;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.context.ContextAttributes;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.enumeration.CountriesEnum;
import org.openl.rules.enumeration.OriginsEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.rules.table.properties.model.Role;
import org.openl.rules.types.impl.DispatchPlan;
import org.openl.types.impl.DomainOpenClass;

/**
 * A project gives a built-in dimension a list of values of its own.
 */
class OwnListOfBuiltInDimensionTest {

    private static final PropertyModel OWN = PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
        Map.of("country.properties", "US=United States\nXK=Kosovo\n", "usState.properties", "~displayName=State\n"));

    @Test
    void listOfAProjectIsToldFromTheBuiltInOne() {
        assertTrue(OWN.dimension("country").ownList());
        assertFalse(OWN.dimension("usState").ownList());
        assertFalse(PropertyModel.builtIn().dimension("country").ownList());
    }

    @Test
    void listThatRepeatsTheBuiltInCodesIsStillOfTheProject() {
        var codes = new StringBuilder();
        for (var country : CountriesEnum.values()) {
            codes.append(country.name()).append('=').append(country.name()).append('\n');
        }
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("country.properties", codes.toString()));

        assertTrue(model.dimension("country").ownList());
    }

    @Test
    void projectOverADependencyKeepsTheListOfTheDependency() {
        var model = PropertyModelLoader.load(List.of(OWN), Map.of("country.properties", "~displayName=Market\n"));

        assertTrue(model.dimension("country").ownList());
        assertEquals(2, model.dimension("country").values().size());
    }

    @Test
    void typesOfTheDimensionTakeTheCodes() {
        var definitions = PropertyDefinitions.of(OWN);

        assertArrayEquals(new String[]{ "US", "XK" }, DomainOpenClass.vocabularyValues(definitions.valueType("Country")));
        assertEquals(String[].class, definitions.byName("country").getType().getInstanceClass());
        assertEquals(UsStatesEnum[].class, definitions.byName("state").getType().getInstanceClass());
        assertEquals(String.class, ContextAttributes.of(OWN).get("country"));
        assertEquals(UsStatesEnum.class, ContextAttributes.of(OWN).get("usState"));
        assertEquals("Country", ContextAttributes.openClass(OWN).getField("country").getType().getName());
        assertEquals(UsStatesEnum.class, ContextAttributes.openClass(OWN).getField("usState").getType().getInstanceClass());
        assertEquals("Country", ContextAttributes.types(OWN).get("country").getName());
        assertEquals(UsStatesEnum.class, ContextAttributes.types(OWN).get("usState").getInstanceClass());
        assertEquals(DefaultRulesRuntimeContext.CONTEXT_PROPERTIES.keySet(),
            ContextAttributes.types(PropertyModel.builtIn()).keySet());
        assertSame(ContextAttributes.openClass(OWN), ContextAttributes.ruleType(OWN));
        assertEquals(IRulesRuntimeContext.class,
            ContextAttributes.ruleType(PropertyModel.builtIn()).getInstanceClass());
    }

    @Test
    void contextTakesACodeAndGivesTheConstantOfIt() throws Exception {
        var context = new DefaultRulesRuntimeContext();
        ContextAttributes.openClass(OWN).getField("country").set(context, "US", null);

        assertEquals("US", context.getValue("country"));
        assertEquals(CountriesEnum.US, context.getCountry());

        context.setValue("country", "XK");
        assertEquals("XK", context.getValue("country"));
        assertNull(context.getCountry());
        assertEquals("XK", context.clone().getValue("country"));

        context.setValue("country", CountriesEnum.DE);
        assertEquals(CountriesEnum.DE, context.getValue("country"));
        context.setValue("lob", "auto");
        assertEquals("auto", context.getLob());
    }

    @Test
    void constantAndCodeOfOneNameMatch() {
        var check = new DispatchPlan.Check("country", "country", Role.IN, List.of("US", "XK"));
        var codes = new TableProperties();
        codes.useDefinitions(PropertyDefinitions.of(OWN));
        codes.setPropertyValue("country", new String[]{ "US", "XK" });
        var constants = new TableProperties();
        constants.setCountry(CountriesEnum.US);
        var code = new DefaultRulesRuntimeContext();
        code.setValue("country", "US");
        var constant = new DefaultRulesRuntimeContext();
        constant.setCountry(CountriesEnum.US);
        var other = new DefaultRulesRuntimeContext();
        other.setValue("country", "XK");

        assertTrue(check.fits(codes, code));
        assertTrue(check.fits(codes, constant));
        assertTrue(check.fits(constants, code));
        assertTrue(check.fits(codes, other));
        assertFalse(check.fits(constants, other));
    }

    @Test
    void typedGettersGiveTheConstantsOfTheCodes() {
        var files = new LinkedHashMap<String, String>();
        files.put("country.properties", "US=United States\nXK=Kosovo\n");
        files.put("origin.properties", "Base=Base\nLocal=Local\n");
        var properties = new TableProperties();
        properties.useDefinitions(PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files)));
        properties.setPropertyValue("country", new String[]{ "US", "XK" });
        properties.setPropertyValue("origin", "Base");

        assertArrayEquals(new CountriesEnum[]{ CountriesEnum.US }, properties.getCountry());
        assertArrayEquals(new String[]{ "US", "XK" }, (String[]) properties.getPropertyValue("country"));
        assertEquals(OriginsEnum.Base, properties.getOrigin());
        properties.setPropertyValue("origin", "Local");
        assertNull(properties.getOrigin());
        assertNull(properties.getState());
    }
}
