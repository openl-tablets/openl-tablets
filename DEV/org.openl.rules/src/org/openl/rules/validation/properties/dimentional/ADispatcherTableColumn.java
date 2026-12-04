package org.openl.rules.validation.properties.dimentional;

import org.openl.rules.dt.DecisionTableColumnHeaders;
import org.openl.rules.table.properties.def.TablePropertyDefinition;

/**
 * Common implementation for columns that are used in dispatcher table, built by dimensional properties.
 *
 * @author DLiauchuk
 */
public abstract class ADispatcherTableColumn implements IDecisionTableColumn {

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

    @Override
    public int getNumberOfLocalParameters() {
        // By default there is only one local parameter in condition.
        return 1;
    }

    @Override
    public String getRuleValue(int ruleIndex) {
        return getRuleValue(ruleIndex, 0);
    }

    @Override
    public String getRuleValue(int ruleIndex, int elementNum) {
        return rules.getRule(ruleIndex).getPropertyValueAsString(dimensionProperty.getName());
    }

    @Override
    public String getTitle() {
        return dimensionProperty.getDisplayName();
    }

    @Override
    public String getColumnType() {
        return DecisionTableColumnHeaders.CONDITION.getHeaderKey();
    }

    protected TablePropertyDefinition getProperty() {
        return dimensionProperty;
    }
}
