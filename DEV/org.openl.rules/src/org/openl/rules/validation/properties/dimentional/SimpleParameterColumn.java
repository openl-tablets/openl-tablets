package org.openl.rules.validation.properties.dimentional;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.table.properties.def.TablePropertyDefinition;
import org.openl.util.OpenClassUtils;

/**
 * Column that is used in the dispatching table, built by dimension properties of the group of tables. Handles the
 * column with simple dimension property(not of array type).
 *
 * @author DLiauchuk
 */
public class SimpleParameterColumn extends ADispatcherTableColumn {

    SimpleParameterColumn(TablePropertyDefinition property, DispatcherTableRules rules) {
        super(property, rules);
    }

    @Override
    public String getCodeExpression() {
        String result;

        var propertyName = getProperty().getName();

        var matchExpression = getProperty().getExpression();

        if (matchExpression != null) {
            var parameterName = propertyName + ADispatcherTableColumn.LOCAL_PARAM_SUFFIX;
            result = matchExpression.getContextAttribute() + " == null || " + matchExpression
                    .getCodeExpression(parameterName);
        } else {
            var message = "Cannot create expression for '%s' property validation.".formatted(propertyName);
            throw new OpenlNotCheckedException(message);
        }
        return result;
    }

    @Override
    public String getParameterDeclaration() {
        var propertyTypeName = OpenClassUtils.requireInstanceClass(getProperty().getType()).getSimpleName();
        return "%s %s%s"
                .formatted(propertyTypeName, getProperty().getName(), ADispatcherTableColumn.LOCAL_PARAM_SUFFIX);
    }
}
