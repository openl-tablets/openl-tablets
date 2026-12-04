package org.openl.rules.table.properties.expressions.sequence;

import java.util.Comparator;

import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.types.impl.DispatchPlan;

public class IntersectedPropertiesPriorityRule implements Comparator<ITableProperties> {
    private final DispatchPlan plan;
    private final FilledPropertiesPriorityRule filledPropertiesRule = new FilledPropertiesPriorityRule();

    public IntersectedPropertiesPriorityRule(DispatchPlan plan) {
        this.plan = plan;
    }

    @Override
    public int compare(ITableProperties tableProperties1, ITableProperties tableProperties2) {
        var result = DispatchPlan.compareNesting(plan.checks(), tableProperties1, tableProperties2);
        if (result != 0) {
            return result;
        }

        // Not intersected and partly intersected properties cannot be
        // sorted. For such cases for partial backward compatibility use
        // the previous version of comparator
        return filledPropertiesRule.compare(tableProperties1, tableProperties2);
    }
}
