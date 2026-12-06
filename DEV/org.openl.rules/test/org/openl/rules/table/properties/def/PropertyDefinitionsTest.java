package org.openl.rules.table.properties.def;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.TablePropertiesOpenClass;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.rules.table.properties.inherit.PropertiesChecker;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.java.JavaOpenClass;

class PropertyDefinitionsTest {

    private static final PropertyDefinitions OWN = PropertyDefinitions.of(model());

    private static PropertyModel model() {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "~displayName=Sales channel\n~description=Where a policy is sold\nWEB=Web\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n@to=maxAge\n");
        files.put("source.properties", "");
        return PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
    }

    @Test
    void builtInModelSharesTheBuiltInDefinitions() {
        assertSame(PropertyDefinitions.builtIn(), PropertyDefinitions.of(PropertyModel.builtIn()));
        assertArrayEquals(DefaultPropertyDefinitions.getDefaultDefinitions(),
            PropertyDefinitions.builtIn().all().toArray());
        assertNull(PropertyDefinitions.builtIn().byName("channel"));
    }

    @Test
    void propertyOfAProjectIsDefinedAsABusinessDimension() {
        var channel = OWN.byName("channel");

        assertNotNull(channel);
        assertEquals("Sales channel", channel.getDisplayName());
        assertEquals("Where a policy is sold", channel.getDescription());
        assertEquals("Business Dimension", channel.getGroup());
        assertEquals(String[].class, channel.getType().getInstanceClass());
        assertEquals("contains(channel)", channel.getExpression().getMatchExpressionStr());
        assertTrue(OWN.isDimensional("channel"));
        assertFalse(OWN.isDimensional("version"));
        assertFalse(OWN.isDimensional("unknown"));
    }

    @Test
    void boundsAndLabelsOfAProjectTakeTheTypeOfTheirDimension() {
        assertEquals(Integer.class, OWN.byName("minAge").getType().getInstanceClass());
        assertEquals("le(age)", OWN.byName("minAge").getExpression().getMatchExpressionStr());
        assertEquals("> minAge", OWN.byName("maxAge").getConstraints().getConstraintsStr());
        assertEquals(String.class, OWN.byName("source").getType().getInstanceClass());
        assertNull(OWN.byName("source").getExpression());
    }

    @Test
    void labelTellsTheVersionsApartOnlyWhenAPriorityRuleNamesIt() {
        assertTrue(OWN.isDimensional("minAge"));
        assertFalse(OWN.isDimensional("source"));
        assertTrue(OWN.isDimensional("origin"));

        var files = Map.of("source.properties", "", "priority.conf", "max source\n");
        var ranked = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files));

        assertTrue(ranked.isDimensional("source"));
        assertFalse(ranked.isDimensional("origin"));
    }

    @Test
    void statusOfADimensionIsTheDeprecationOfItsProperties() {
        var files = new LinkedHashMap<String, String>();
        files.put("lob.properties", "@status=disabled\n");
        files.put("country.properties", "@status=deprecated\n");
        var definitions = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files));

        assertEquals("disabled", definitions.byName("lob").getDeprecation());
        assertTrue(definitions.byName("lob").isDisabled());
        assertEquals("deprecated", definitions.byName("country").getDeprecation());
        assertNull(definitions.byName("state").getDeprecation());
    }

    @Test
    void propertiesOfAProjectFollowTheBuiltInBusinessOnes() {
        var names = OWN.all().stream().map(TablePropertyDefinition::getName).toList();

        assertEquals(List.of("state", "channel", "minAge", "maxAge", "source", "version"),
            names.subList(names.indexOf("state"), names.indexOf("version") + 1));
        assertEquals("nature", names.getLast());
    }

    @Test
    void propertyOfAProjectIsCheckedAsABuiltInBusinessOne() {
        var decision = XlsNodeTypes.XLS_DT.toString();
        var datatype = XlsNodeTypes.XLS_DATATYPE.toString();

        assertTrue(PropertiesChecker.isPropertySuitableForTableType(OWN, "channel", decision));
        assertFalse(PropertiesChecker.isPropertySuitableForTableType(OWN, "channel", datatype));
        assertTrue(PropertiesChecker.isPropertySuitableForLevel(OWN, InheritanceLevel.MODULE, "channel"));
        assertFalse(PropertiesChecker.isPropertySuitableForLevel(OWN, InheritanceLevel.GLOBAL, "channel"));
        assertFalse(PropertiesChecker.isPropertySuitableForLevel(InheritanceLevel.TABLE, "channel"));
    }

    @Test
    void endOfAPeriodOfDatesStandsForTheEndOfItsDay() {
        var own = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("term.properties", "@type=Date\n@from=termStart\n@to=termEnd\n")));
        var day = new GregorianCalendar(2026, Calendar.DECEMBER, 31).getTime();
        var end = new GregorianCalendar(2026, Calendar.DECEMBER, 31, 23, 59, 59).getTime();
        end.setTime(end.getTime() + 999);
        var told = new TableProperties();
        told.useDefinitions(own);
        told.setFieldValue("termStart", day);
        told.setFieldValue("termEnd", day);
        var toldLater = new TableProperties();
        toldLater.setFieldValue("termEnd", day);
        toldLater.useDefinitions(own);

        assertTrue(own.isPeriodEnd("termEnd"));
        assertFalse(own.isPeriodEnd("termStart"));
        assertFalse(OWN.isPeriodEnd("maxAge"));
        assertTrue(PropertyDefinitions.builtIn().isPeriodEnd("expirationDate"));
        assertTrue(own.isPeriodEnd("endRequestDate"));
        assertFalse(PropertyDefinitions.builtIn().isPeriodEnd("termEnd"));
        assertEquals(day, told.getPropertyValue("termStart"));
        assertEquals(end, told.getPropertyValue("termEnd"));
        assertEquals(end, toldLater.getPropertyValue("termEnd"));
    }

    @Test
    void typeOfThePropertiesTakesThePropertiesOfAProjectAsFields() {
        var type = TablePropertiesOpenClass.of(OWN);
        var properties = new TableProperties();
        properties.useDefinitions(OWN);

        type.getField("channel").set(properties, new String[]{ "WEB" }, null);
        type.getField("lob").set(properties, new String[]{ "auto" }, null);

        assertInstanceOf(TablePropertiesOpenClass.class, type);
        assertArrayEquals(new String[]{ "WEB" }, (String[]) type.getField("channel").get(properties, null));
        assertEquals("WEB", properties.getPropertyValueAsString("channel"));
        assertEquals(java.util.Set.of("channel", "lob"), properties.getAllDimensionalProperties().keySet());
        assertTrue(type.getField("channel").isWritable());
        assertSame(type, type.getField("channel").getDeclaringClass());
        assertNull(type.getField("unknown"));
        assertSame(JavaOpenClass.getOpenClass(TableProperties.class),
            TablePropertiesOpenClass.of(PropertyDefinitions.builtIn()));
    }

    @Test
    void tableWithNoProjectDoesNotCountAnUnknownPropertyAsDimensional() {
        var properties = new TableProperties();

        properties.setPropertyValue("channel", new String[]{ "WEB" });

        assertEquals(java.util.Set.of(), properties.getAllDimensionalProperties().keySet());
    }
}
