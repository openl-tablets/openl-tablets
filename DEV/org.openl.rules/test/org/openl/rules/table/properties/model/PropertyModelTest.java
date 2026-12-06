package org.openl.rules.table.properties.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import org.openl.rules.table.properties.def.DefaultPropertyDefinitions;
import org.openl.rules.table.properties.def.TablePropertyDefinition;

/**
 * Checks the built-in files: the business properties they declare, their values against the Java enums and the
 * priority rules.
 */
class PropertyModelTest {

    private static final Map<String, Role> ROLE_OF_OPERATION = Map
        .of("LE", Role.FROM, "GE", Role.TO, "CONTAINS", Role.IN, "EQ", Role.IS);

    private final PropertyModel model = PropertyModel.builtIn();

    @Test
    void builtInModelIsShared() {
        assertSame(model, PropertyModel.builtIn());
    }

    @Test
    void everyBuiltInFileIsNamed() throws IOException {
        var folder = Path.of("src" + PropertyModel.BUILT_IN_FOLDER);
        try (var files = Files.list(folder)) {
            var names = files.map(file -> file.getFileName().toString()).collect(Collectors.toSet());
            assertEquals(names, Set.copyOf(PropertyModel.BUILT_IN_FILES));
        }
    }

    @Test
    void declaresTheBusinessPropertiesOfTheDefinitions() {
        var business = businessDefinitions();
        assertEquals(15, business.size());
        assertEquals(business.stream().map(TablePropertyDefinition::getName).collect(Collectors.toSet()),
            model.propertyNames());
        business.forEach(this::assertDeclared);
    }

    private void assertDeclared(TablePropertyDefinition definition) {
        var name = definition.getName();
        var property = model.property(name);
        var dimension = model.dimensionOf(name);
        assertNotNull(property, name);
        assertNotNull(dimension, name);
        assertEquals(definition.getDisplayName(), property.displayName(), name);
        assertEquals(definition.getDescription(), property.description(), name);
        assertEquals(Status.ACTIVE, dimension.status(), name);
        assertRole(definition, property, dimension);
        assertType(definition, property, dimension);
    }

    private static void assertRole(TablePropertyDefinition definition, TableProperty property, Dimension dimension) {
        var expression = definition.getExpression();
        if (expression == null) {
            assertEquals(Role.LABEL, property.role(), property.name());
            assertTrue(dimension.isLabel(), property.name());
            return;
        }
        assertEquals(ROLE_OF_OPERATION.get(expression.getOperationName()), property.role(), property.name());
        assertEquals(expression.getContextAttribute(), dimension.name(), property.name());
        assertFalse(dimension.isLabel(), property.name());
    }

    private static void assertType(TablePropertyDefinition definition, TableProperty property, Dimension dimension) {
        var type = definition.getType().getInstanceClass();
        var isList = type.isArray();
        var element = isList ? type.getComponentType() : type;
        assertEquals(isList, property.role() == Role.IN, property.name());
        if (element.isEnum()) {
            assertEquals(ValueType.ENUM, dimension.type(), property.name());
            var constants = Arrays.stream(element.getEnumConstants())
                .map(constant -> new Value(((Enum<?>) constant).name(), constant.toString()))
                .toList();
            assertEquals(constants, dimension.values(), property.name());
        } else {
            assertEquals(element == Date.class ? ValueType.DATE : ValueType.STRING, dimension.type(), property.name());
            assertSame(element == Date.class ? Date.class : String.class, element, property.name());
            assertTrue(dimension.values().isEmpty(), property.name());
        }
    }

    @Test
    void theCountriesAreTheIsoCodesInTheirOrder() {
        var codes = model.dimension("country").values().stream().map(Value::code).toList();
        var iso = Locale.getISOCountries(Locale.IsoCountryCode.PART1_ALPHA2).stream().sorted().toList();
        assertEquals(iso, codes);
    }

    @Test
    void aPeriodIsOneDimensionOfTwoProperties() {
        var currentDate = model.dimension("currentDate");
        assertNotNull(currentDate);
        assertEquals(List.of("effectiveDate", "expirationDate"),
            currentDate.properties().stream().map(TableProperty::name).toList());
        assertEquals("Current Date", currentDate.displayName());
        assertEquals("effectiveDate", currentDate.property(Role.FROM).name());
        assertEquals("expirationDate", currentDate.property(Role.TO).name());
        assertNull(currentDate.property(Role.IN));
        var requestDate = model.dimension("requestDate");
        assertNotNull(requestDate);
        assertEquals("startRequestDate", requestDate.property(Role.FROM).name());
        assertEquals("endRequestDate", requestDate.property(Role.TO).name());
    }

    @Test
    void theConstraintsOfTheDatesAreThePeriods() {
        for (var definition : businessDefinitions()) {
            var constraints = definition.getConstraints();
            var text = constraints == null ? "" : constraints.getConstraintsStr();
            if (text.startsWith("<") || text.startsWith(">")) {
                var other = text.substring(1).strip();
                var role = text.startsWith("<") ? Role.TO : Role.FROM;
                assertEquals(other, model.dimensionOf(definition.getName()).property(role).name());
            }
        }
    }

    @Test
    void thePriorityIsTheOrderOfTheSorter() {
        assertEquals(List.of(new PriorityRule(PriorityRule.Kind.MAX, "startRequestDate"),
            new PriorityRule(PriorityRule.Kind.MIN, "endRequestDate"),
            new PriorityRule(PriorityRule.Kind.MAX, "effectiveDate"),
            new PriorityRule(PriorityRule.Kind.MAX, "origin")), model.priority());
    }

    @Test
    void anUnknownNameGivesNothing() {
        assertNull(model.dimension("channel"));
        assertNull(model.dimensionOf("channel"));
        assertNull(model.property("channel"));
        assertEquals(13, model.dimensions().size());
    }

    private static List<TablePropertyDefinition> businessDefinitions() {
        return Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
            .filter(definition -> "Business Dimension".equals(definition.getGroup()))
            .toList();
    }
}
