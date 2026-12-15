package org.openl.rules.validation.properties.dimentional;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.table.properties.def.TablePropertyDefinition;
import org.openl.util.OpenClassUtils;

/**
 * Column that is used in the dispatching table, built by dimension properties of the group of tables. Handles the
 * column with array dimension property.
 *
 * @author DLiauchuk
 */
public class ArrayParameterColumn extends ADispatcherTableColumn {

    ArrayParameterColumn(TablePropertyDefinition arrayDimensionProperty, DispatcherTableRules rules) {
        super(arrayDimensionProperty, rules);
        validate();
    }

    private void validate() {
        if (!OpenClassUtils.requireInstanceClass(getProperty().getType()).isArray()) {
            throw new OpenlNotCheckedException("Cannot create array parameter column for not an array property");
        }
    }

    @Override
    public String getCodeExpression() {
        // array values can have only "contains" operation
        var contextAttribute = getProperty().getExpression().getContextAttribute();
        return "%s == null || contains(%s,%s)".formatted(contextAttribute, getLocalParameterName(), contextAttribute);
    }

    @Override
    public String getParameterDeclaration() {
        var componentType = OpenClassUtils.requireInstanceClass(getProperty().getType()).getComponentType();
        return componentType.getSimpleName() + "[] " + getLocalParameterName();
    }

    private String getLocalParameterName() {
        return getProperty().getName() + ADispatcherTableColumn.LOCAL_PARAM_SUFFIX;
    }
}
