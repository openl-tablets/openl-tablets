package org.openl.rules.types.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.enumeration.OriginsEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.rules.table.properties.model.Role;

class DispatchPlanTest {

    private static final DispatchPlan PLAN = DispatchPlan.builtIn();
    /** The end of a period is the end of its day, so the dates of a test are days apart. */
    private static final long DAY = 24 * 60 * 60 * 1000L;

    @Test
    void builtInChecksFollowTheDimensions() {
        var checks = PLAN.checks().stream().map(check -> check.property() + " " + check.role() + " " + check.attribute());

        assertEquals(List.of("effectiveDate FROM currentDate",
            "expirationDate TO currentDate",
            "startRequestDate FROM requestDate",
            "endRequestDate TO requestDate",
            "caRegions IN caRegion",
            "caProvinces IN caProvince",
            "country IN country",
            "region IN region",
            "currency IN currency",
            "lang IN lang",
            "lob IN lob",
            "usregion IN usRegion",
            "state IN usState",
            "nature IS nature"), checks.toList());
    }

    @Test
    void contextTakesPartOnlyInTheChecksOfItsValues() {
        var context = new DefaultRulesRuntimeContext();
        context.setCurrentDate(new Date(1000));
        context.setLob("auto");

        var properties = PLAN.checks(context).stream().map(DispatchPlan.Check::property).toList();

        assertEquals(List.of("effectiveDate", "expirationDate", "lob"), properties);
    }

    @Test
    void periodFitsFromItsStartToItsEnd() {
        var table = table(properties -> {
            properties.setEffectiveDate(new Date(1000));
            properties.setExpirationDate(new Date(2000));
        });

        assertFalse(fits(table, context -> context.setCurrentDate(new Date(999))));
        assertTrue(fits(table, context -> context.setCurrentDate(new Date(1000))));
        assertTrue(fits(table, context -> context.setCurrentDate(new Date(2000))));
        assertFalse(fits(table, context -> context.setCurrentDate(new Date(2000 + 2 * DAY))));
    }

    @Test
    void listFitsOneOfItsValues() {
        var table = table(properties -> properties.setState(UsStatesEnum.NY, UsStatesEnum.CA));

        assertTrue(fits(table, context -> context.setUsState(UsStatesEnum.CA)));
        assertFalse(fits(table, context -> context.setUsState(UsStatesEnum.TX)));
    }

    @Test
    void singleValueFitsTheSameValue() {
        var table = table(properties -> properties.setNature("quote"));

        assertTrue(fits(table, context -> context.setNature("quote")));
        assertFalse(fits(table, context -> context.setNature("policy")));
    }

    @Test
    void missingValueFitsEverything() {
        var empty = table(properties -> properties.setLob());
        var none = new TableProperties();

        assertTrue(fits(empty, context -> context.setLob("auto")));
        assertTrue(fits(none, context -> context.setLob("auto")));
        assertTrue(fits(table(properties -> properties.setLob("home")), context -> {
        }));
    }

    @Test
    void listsIntersect() {
        var check = check("lob");

        assertEquals(IntersectionType.EQUALS, check.intersection(lob("a", "b"), lob("b", "a")));
        assertEquals(IntersectionType.NESTED, check.intersection(lob("a"), lob("a", "b")));
        assertEquals(IntersectionType.CONTAINS, check.intersection(lob("a", "b"), lob("a")));
        assertEquals(IntersectionType.PARTLY_INTERSECTS, check.intersection(lob("a", "b"), lob("b", "c")));
        assertEquals(IntersectionType.PARTLY_INTERSECTS, check.intersection(lob("a", "b", "d"), lob("b", "c")));
        assertEquals(IntersectionType.NO_INTERSECTION, check.intersection(lob("a"), lob("b")));
        assertEquals(IntersectionType.CONTAINS, check.intersection(new TableProperties(), lob("a")));
        assertEquals(IntersectionType.NESTED, check.intersection(lob("a"), new TableProperties()));
        assertEquals(IntersectionType.EQUALS, check.intersection(new TableProperties(), new TableProperties()));
    }

    @Test
    void singleValuesIntersectWhenEqual() {
        var check = check("nature");
        var quote = table(properties -> properties.setNature("quote"));

        assertEquals(IntersectionType.EQUALS, check.intersection(quote, table(p -> p.setNature("quote"))));
        assertEquals(IntersectionType.NO_INTERSECTION, check.intersection(quote, table(p -> p.setNature("policy"))));
        assertEquals(IntersectionType.NESTED, check.intersection(quote, new TableProperties()));
    }

    @Test
    void boundsOfPeriodDoNotIntersect() {
        var first = table(properties -> properties.setEffectiveDate(new Date(1000)));
        var second = table(properties -> properties.setEffectiveDate(new Date(2000)));

        assertEquals(IntersectionType.UNKNOWN, check("effectiveDate").intersection(first, second));
    }

    @Test
    void builtInPriorityTakesTheRulesInTheirOrder() {
        var late = table(properties -> properties.setEffectiveDate(new Date(2000)));
        var early = table(properties -> properties.setEffectiveDate(new Date(1000)));
        var deviation = table(properties -> properties.setOrigin(OriginsEnum.Deviation));
        var base = table(properties -> properties.setOrigin(OriginsEnum.Base));
        var lateRequest = table(properties -> {
            properties.setStartRequestDate(new Date(2000));
            properties.setEffectiveDate(new Date(1000));
        });

        assertTrue(PLAN.comparePriority(late, early) < 0);
        assertTrue(PLAN.comparePriority(early, new TableProperties()) < 0);
        assertTrue(PLAN.comparePriority(deviation, base) < 0);
        assertTrue(PLAN.comparePriority(lateRequest, late) < 0);
        assertEquals(0, PLAN.comparePriority(late, table(properties -> properties.setEffectiveDate(new Date(2000)))));
    }

    @Test
    void endOfRequestPeriodPrefersTheEarlierDate() {
        var early = table(properties -> properties.setEndRequestDate(new Date(1000)));
        var late = table(properties -> properties.setEndRequestDate(new Date(1000 + 2 * DAY)));

        assertTrue(PLAN.comparePriority(early, late) < 0);
    }

    @Test
    void orderPutsTheMoreSpecificTableFirst() {
        var narrow = lob("a");
        var wide = lob("a", "b");

        assertTrue(PLAN.order().compare(narrow, wide) < 0);
        assertTrue(PLAN.order().compare(wide, narrow) > 0);
    }

    @Test
    void specificRulePrefersTheShorterList() {
        var model = PropertyModelLoader.load(Map.of("lob.properties",
            "@type=String\n@in=lob\n",
            "priority.conf",
            "specific lob\n"), Set.of());
        var plan = DispatchPlan.of(model);

        assertEquals(List.of(new DispatchPlan.Check("lob", "lob", Role.IN, List.of())), plan.checks());
        assertTrue(plan.comparePriority(lob("a"), lob("b", "c")) < 0);
        assertTrue(plan.comparePriority(lob("a"), new TableProperties()) < 0);
        assertTrue(plan.comparePriority(table(properties -> properties.setLob()), lob("a")) > 0);
        assertEquals(0, plan.comparePriority(lob("a"), lob("b")));
    }

    @Test
    void attributeOfAProjectTakesPartInItsCheck() {
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()), Map.of("channel.properties", "WEB=Web\n"));
        var plan = DispatchPlan.of(model);
        var context = new DefaultRulesRuntimeContext();
        context.setValue("channel", "WEB");

        assertEquals(List.of(new DispatchPlan.Check("channel", "channel", Role.IN, List.of("WEB"))), plan.checks(context));
        assertEquals(List.of(), PLAN.checks(context));
    }

    @Test
    void disabledDimensionHasNoCheckAndNoPriorityRule() {
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("lob.properties", "@status=disabled\n", "priority.conf", "specific lob\n"));
        var plan = DispatchPlan.of(model);

        assertTrue(plan.checks().stream().noneMatch(check -> "lob".equals(check.property())));
        assertTrue(plan.checks().stream().anyMatch(check -> "state".equals(check.property())));
        assertEquals(0, plan.comparePriority(lob("a"), lob("b", "c")));
    }

    @Test
    void labelHasNoCheck() {
        assertTrue(PLAN.checks().stream().noneMatch(check -> "origin".equals(check.property())));
    }

    @Test
    void rangeOfCodesGoesByTheirOrderInTheFile() {
        var plan = DispatchPlan.of(tiers("@from=minRiskTier\n@to=maxRiskTier\n", Map.of()));
        var context = new DefaultRulesRuntimeContext();
        context.setValue("riskTier", "HIGH");

        assertTrue(fits(plan, tier("minRiskTier", "MEDIUM"), context));
        assertTrue(fits(plan, tier("minRiskTier", "HIGH"), context));
        assertTrue(fits(plan, tier("maxRiskTier", "HIGH"), context));
        assertFalse(fits(plan, tier("maxRiskTier", "MEDIUM"), context));
        context.setValue("riskTier", "LOW");
        assertFalse(fits(plan, tier("minRiskTier", "MEDIUM"), context));
        assertTrue(fits(plan, tier("maxRiskTier", "MEDIUM"), context));
    }

    @Test
    void maxAndMinRulesGoByTheOrderOfTheCodes() {
        var max = DispatchPlan.of(tiers("@from=minRiskTier\n", Map.of("priority.conf", "max minRiskTier\n")));
        var min = DispatchPlan.of(tiers("@from=minRiskTier\n", Map.of("priority.conf", "min minRiskTier\n")));
        var medium = tier("minRiskTier", "MEDIUM");
        var high = tier("minRiskTier", "HIGH");

        assertTrue(max.comparePriority(high, medium) < 0);
        assertTrue(max.comparePriority(medium, high) > 0);
        assertTrue(min.comparePriority(medium, high) < 0);
        assertTrue(max.comparePriority(medium, new TableProperties()) < 0);
        assertEquals(0, max.comparePriority(high, tier("minRiskTier", "HIGH")));
    }

    @Test
    void valueOfAnotherTypeIsAnErrorThatNamesTheAttribute() {
        var plan = DispatchPlan.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("age.properties", "@type=Integer\n@from=minAge\n")));
        var context = new DefaultRulesRuntimeContext();
        context.setValue("age", 20L);
        var table = table(properties -> properties.setFieldValue("minAge", 18));

        var e = assertThrows(IllegalArgumentException.class, () -> fits(plan, table, context));

        assertEquals("Value '20' of the attribute 'age' of the runtime context is of the type Long, which is not the "
                + "type of the property 'minAge'.", e.getMessage());
    }

    /** A dimension whose codes are not in the order of the alphabet. */
    private static PropertyModel tiers(String settings, Map<String, String> more) {
        var files = new HashMap<>(more);
        files.put("riskTier.properties", "@type=Enum\n" + settings + "LOW=Low\nMEDIUM=Medium\nHIGH=High\n");
        return PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
    }

    private static TableProperties tier(String property, String code) {
        return table(properties -> properties.setFieldValue(property, code));
    }

    private static boolean fits(DispatchPlan plan, TableProperties table, DefaultRulesRuntimeContext context) {
        return plan.checks().stream().allMatch(check -> check.fits(table, context));
    }

    private static DispatchPlan.Check check(String property) {
        return PLAN.checks().stream().filter(check -> property.equals(check.property())).findFirst().orElseThrow();
    }

    private static TableProperties lob(String... values) {
        return table(properties -> properties.setLob(values));
    }

    private static TableProperties table(Consumer<TableProperties> values) {
        var properties = new TableProperties();
        values.accept(properties);
        return properties;
    }

    private static boolean fits(TableProperties table, Consumer<DefaultRulesRuntimeContext> values) {
        var context = new DefaultRulesRuntimeContext();
        values.accept(context);
        return PLAN.checks().stream().allMatch(check -> check.fits(table, context));
    }
}
