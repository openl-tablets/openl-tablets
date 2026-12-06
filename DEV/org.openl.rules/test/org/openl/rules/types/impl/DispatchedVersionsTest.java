package org.openl.rules.types.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.method.ITablePropertiesMethod;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.types.IOpenMethod;

/**
 * Checks that the prepared versions choose the version the versions compared one by one choose.
 */
class DispatchedVersionsTest {

    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static final UsStatesEnum[] STATES = {UsStatesEnum.NY, UsStatesEnum.CA, UsStatesEnum.TX, UsStatesEnum.FL};
    private static final String[] LOBS = {"auto", "home", "life"};
    private static final String[] TIERS = {"LOW", "MEDIUM", "HIGH"};
    private static final String[] CHANNELS = {"WEB", "AGENT", "BROKER"};

    @Test
    void builtInPropertiesChooseAsBefore() {
        chooseAsBefore(DispatchPlan.builtIn(), 20_000);
    }

    @Test
    void propertiesOfAProjectChooseAsBefore() {
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("riskTier.properties",
                "@from=minRiskTier\n@to=maxRiskTier\nLOW=Low\nMEDIUM=Medium\nHIGH=High\n",
                "channel.properties",
                "WEB=Web\nAGENT=Agent\nBROKER=Broker\n",
                "age.properties",
                "@type=Integer\n@from=minAge\n@to=maxAge\n",
                "priority.conf",
                "max minRiskTier\nspecific channel\nmax minAge\n"));

        chooseAsBefore(DispatchPlan.of(model), 20_000);
    }

    @Test
    void valueOfAnotherTypeIsReportedEvenWhenAHigherVersionFits() {
        var newest = new TableProperties();
        newest.setEffectiveDate(new Date(5 * DAY));
        var withLob = new TableProperties();
        withLob.setEffectiveDate(new Date(DAY));
        withLob.setFieldValue("minAge", 18);
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("age.properties", "@type=Integer\n@from=minAge\n@to=maxAge\n"));
        var versions = new DispatchedVersions(List.of(method(newest), method(withLob)), DispatchPlan.of(model));
        var context = new DefaultRulesRuntimeContext();
        context.setCurrentDate(new Date(9 * DAY));
        context.setValue("age", "old");

        assertThrows(IllegalArgumentException.class, () -> versions.select(context));
    }

    private static void chooseAsBefore(DispatchPlan plan, int cases) {
        var random = new Random(7115);
        var decided = 0;
        for (var i = 0; i < cases; i++) {
            var candidates = new ArrayList<IOpenMethod>();
            var count = 1 + random.nextInt(random.nextInt(4) == 0 ? 40 : 9);
            for (var version = 0; version < count; version++) {
                candidates.add(method(properties(random, plan)));
            }
            var context = context(random, plan);

            var forward = before(candidates, context, plan);
            var backward = before(candidates.reversed(), context, plan);
            if (forward.equals(backward)) {
                // The versions compared in another order choose the same ones, so there is one right answer.
                decided++;
                var chosen = new DispatchedVersions(candidates, plan).select(context);
                assertEquals(forward, Set.copyOf(chosen), () -> describe(candidates, context));
                assertEquals(forward.size(), chosen.size());
            }
        }
        assertTrue(decided > cases * 9 / 10, "Too few cases have one answer: " + decided);
    }

    private static String describe(List<IOpenMethod> candidates, IRulesRuntimeContext context) {
        return candidates.stream()
            .map(candidate -> PropertiesHelper.getTableProperties(candidate).getAllProperties().toString())
            .toList() + " for " + context;
    }

    private static TableProperties properties(Random random, DispatchPlan plan) {
        var properties = new TableProperties();
        if (random.nextInt(3) > 0) {
            properties.setEffectiveDate(new Date(random.nextInt(4) * 10 * DAY));
        }
        if (random.nextInt(4) == 0) {
            properties.setExpirationDate(new Date((20 + random.nextInt(4) * 10) * DAY));
        }
        if (random.nextInt(2) == 0) {
            properties.setState(some(random, STATES).toArray(UsStatesEnum[]::new));
        }
        if (random.nextInt(3) == 0) {
            properties.setLob(some(random, LOBS).toArray(String[]::new));
        }
        if (random.nextInt(5) == 0) {
            properties.setNature(LOBS[random.nextInt(2)]);
        }
        if (plan != DispatchPlan.builtIn()) {
            if (random.nextInt(3) == 0) {
                properties.setFieldValue("minRiskTier", TIERS[random.nextInt(TIERS.length)]);
            }
            if (random.nextInt(4) == 0) {
                properties.setFieldValue("maxRiskTier", TIERS[random.nextInt(TIERS.length)]);
            }
            if (random.nextInt(3) == 0) {
                properties.setFieldValue("channel", some(random, CHANNELS).toArray(String[]::new));
            }
            if (random.nextInt(3) == 0) {
                properties.setFieldValue("minAge", random.nextInt(4) * 10);
            }
        }
        return properties;
    }

    private static <T> List<T> some(Random random, T[] values) {
        var some = new ArrayList<T>();
        for (var value : values) {
            if (random.nextInt(2) == 0) {
                some.add(value);
            }
        }
        return some;
    }

    private static IRulesRuntimeContext context(Random random, DispatchPlan plan) {
        var context = new DefaultRulesRuntimeContext();
        if (random.nextInt(5) > 0) {
            context.setCurrentDate(new Date(random.nextInt(50) * DAY));
        }
        if (random.nextInt(3) > 0) {
            context.setUsState(STATES[random.nextInt(STATES.length)]);
        }
        if (random.nextInt(2) == 0) {
            context.setLob(LOBS[random.nextInt(LOBS.length)]);
        }
        if (random.nextInt(4) == 0) {
            context.setNature(LOBS[random.nextInt(2)]);
        }
        if (plan != DispatchPlan.builtIn()) {
            if (random.nextInt(2) == 0) {
                context.setValue("riskTier", TIERS[random.nextInt(TIERS.length)]);
            }
            if (random.nextInt(2) == 0) {
                context.setValue("channel", CHANNELS[random.nextInt(CHANNELS.length)]);
            }
            if (random.nextInt(2) == 0) {
                context.setValue("age", random.nextInt(40));
            }
        }
        return context;
    }

    private static IOpenMethod method(ITableProperties properties) {
        return (IOpenMethod) Proxy.newProxyInstance(DispatchedVersionsTest.class.getClassLoader(),
            new Class<?>[]{IOpenMethod.class, ITablePropertiesMethod.class},
            (proxy, called, arguments) -> switch (called.getName()) {
                case "getMethodProperties" -> properties;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == arguments[0];
                case "toString" -> properties.getAllProperties().toString();
                default -> throw new UnsupportedOperationException(called.getName());
            });
    }

    /** The choice as it was made before the versions were prepared: every version compared with the context. */
    private static Set<IOpenMethod> before(Collection<IOpenMethod> candidates,
                                           IRulesRuntimeContext context,
                                           DispatchPlan plan) {
        var selected = new LinkedHashSet<>(candidates);
        var checks = plan.checks(context);
        if (!checks.isEmpty()) {
            selected.removeIf(method -> checks.stream()
                .anyMatch(check -> !check.fits(PropertiesHelper.getTableProperties(method), context)));
        }
        if (selected.size() > 1) {
            var notPrior = new ArrayList<IOpenMethod>();
            var mostPriority = new ArrayList<IOpenMethod>();
            for (var candidate : selected) {
                var properties = PropertiesHelper.getTableProperties(candidate);
                var cmp = mostPriority.isEmpty() ? 0
                        : plan.comparePriority(properties, PropertiesHelper.getTableProperties(mostPriority.getFirst()));
                if (cmp < 0) {
                    notPrior.addAll(mostPriority);
                    mostPriority.clear();
                }
                (cmp <= 0 ? mostPriority : notPrior).add(candidate);
            }
            notPrior.forEach(selected::remove);
            if (selected.size() > 1) {
                notPrior.clear();
                mostPriority.clear();
                for (var candidate : selected) {
                    if (mostPriority.isEmpty() || checks.isEmpty()) {
                        mostPriority.add(candidate);
                    } else {
                        selectByProperties(candidate, mostPriority, notPrior, checks);
                    }
                }
            }
            notPrior.forEach(selected::remove);
        }
        return new HashSet<>(selected);
    }

    private static void selectByProperties(IOpenMethod candidate,
                                           List<IOpenMethod> mostPriority,
                                           List<IOpenMethod> notPrior,
                                           List<DispatchPlan.Check> checks) {
        var properties = PropertiesHelper.getTableProperties(candidate);
        var higher = 0;
        var lower = 0;
        for (var kept : mostPriority) {
            var nesting = DispatchPlan.compareNesting(checks, properties, PropertiesHelper.getTableProperties(kept));
            if (nesting < 0) {
                higher++;
            } else if (nesting > 0) {
                lower++;
            }
        }
        if (higher == mostPriority.size()) {
            notPrior.addAll(mostPriority);
            mostPriority.clear();
            mostPriority.add(candidate);
        } else if (lower == mostPriority.size()) {
            notPrior.add(candidate);
        } else {
            mostPriority.add(candidate);
        }
    }
}
