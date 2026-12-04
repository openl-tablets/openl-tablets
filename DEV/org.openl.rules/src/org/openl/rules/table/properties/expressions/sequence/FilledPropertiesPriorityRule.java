package org.openl.rules.table.properties.expressions.sequence;

import java.util.Comparator;
import java.util.Objects;

import org.openl.rules.table.properties.ITableProperties;

/**
 * Common priority rule that supports case when several rules match the runtime context. In this case the most filled by
 * properties rule sill be selected.
 *
 * @author PUdalau
 */
public class FilledPropertiesPriorityRule implements Comparator<ITableProperties> {

    @Override
    public int compare(ITableProperties properties1, ITableProperties properties2) {
        return Integer.compare(getNumberOfSpecifiedProperties(properties2),
                getNumberOfSpecifiedProperties(properties1));
    }

    public static int getNumberOfSpecifiedProperties(ITableProperties properties) {
        return (int) properties.getAllDimensionalProperties().values().stream().filter(Objects::nonNull).count();
    }

}
