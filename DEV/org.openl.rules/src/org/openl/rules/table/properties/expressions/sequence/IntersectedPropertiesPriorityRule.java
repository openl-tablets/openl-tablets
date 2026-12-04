package org.openl.rules.table.properties.expressions.sequence;

import java.util.Comparator;
import java.util.List;

import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.def.TablePropertyDefinitionUtils;
import org.openl.rules.types.impl.DefaultPropertiesIntersectionFinder;

public class IntersectedPropertiesPriorityRule implements Comparator<ITableProperties> {
    private static final List<String> PROPERTY_NAMES = List
            .of(TablePropertyDefinitionUtils.getDimensionalTablePropertiesNames());
    private final DefaultPropertiesIntersectionFinder intersectionMatcher = new DefaultPropertiesIntersectionFinder();
    private final FilledPropertiesPriorityRule filledPropertiesRule = new FilledPropertiesPriorityRule();

    @Override
    public int compare(ITableProperties tableProperties1, ITableProperties tableProperties2) {
        var result = intersectionMatcher.compareNesting(PROPERTY_NAMES, tableProperties1, tableProperties2);
        if (result != 0) {
            return result;
        }

        // Not intersected and partly intersected properties cannot be
        // sorted. For such cases for partial backward compatibility use
        // the previous version of comparator
        return filledPropertiesRule.compare(tableProperties1, tableProperties2);
    }
}
