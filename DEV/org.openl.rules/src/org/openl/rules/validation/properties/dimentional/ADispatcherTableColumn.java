package org.openl.rules.validation.properties.dimentional;

import org.openl.rules.dt.DecisionTableColumnHeaders;
import org.openl.rules.table.properties.def.TablePropertyDefinition;

/**
 * A condition column of the dispatcher table built by dimensional properties.
 * <p>
 * From top to bottom the column holds its type, the code expression, the parameter declaration, the title and then
 * one value per rule.
 *
 * @author DLiauchuk
 */
public abstract class ADispatcherTableColumn {

    public static final String LOCAL_PARAM_SUFFIX = "Local";

    /**
     * All rules for given condition.
     */
    private final DispatcherTableRules rules;

    /**
     * Dimension property that will be used in given condition
     */
    private final TablePropertyDefinition dimensionProperty;

    ADispatcherTableColumn(TablePropertyDefinition dimensionProperty, DispatcherTableRules rules) {
        this.dimensionProperty = dimensionProperty;
        this.rules = rules;
    }

    /** The expression of the condition, such as {@code paramLocal == paramIncome}. */
    public abstract String getCodeExpression();

    /** The declaration of the local parameter, such as {@code String paramLocal}. */
    public abstract String getParameterDeclaration();

    /** The value of the condition for the rule. */
    public String getRuleValue(int ruleIndex) {
        return rules.getRule(ruleIndex).getPropertyValueAsString(dimensionProperty.getName());
    }

    public String getTitle() {
        return dimensionProperty.getDisplayName();
    }

    public String getColumnType() {
        return DecisionTableColumnHeaders.CONDITION.getHeaderKey();
    }

    protected TablePropertyDefinition getProperty() {
        return dimensionProperty;
    }
}
