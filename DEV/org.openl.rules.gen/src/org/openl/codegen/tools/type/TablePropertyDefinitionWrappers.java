package org.openl.codegen.tools.type;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import org.openl.rules.table.properties.def.TablePropertyDefinition;

public class TablePropertyDefinitionWrappers {

    private final List<TablePropertyDefinitionWrapper> wrappers;

    public TablePropertyDefinitionWrappers(TablePropertyDefinition[] definitions) {
        wrappers = Arrays.stream(definitions).map(TablePropertyDefinitionWrapper::new).toList();
    }

    private List<TablePropertyDefinitionWrapper> dimensional(Predicate<TablePropertyDefinitionWrapper> filter) {
        return wrappers.stream().filter(w -> w.getDefinition().isDimensional() && filter.test(w)).toList();
    }

    public List<TablePropertyDefinitionWrapper> getDimensionalPropertiesWithContextVar() {
        return dimensional(wrapper -> wrapper.getContextVar() != null);
    }

    public List<TablePropertyDefinitionWrapper> getDimensionalPropertiesWithMatchExpression() {
        return dimensional(wrapper -> wrapper.getDefinition().getExpression() != null);
    }

    public List<TablePropertyDefinitionWrapper> getGapOverlapDimensionalProperties() {
        return dimensional(wrapper -> "CONTAINS".equalsIgnoreCase(wrapper.getOperation()) || "EQ"
                .equalsIgnoreCase(wrapper.getOperation()));
    }
}
