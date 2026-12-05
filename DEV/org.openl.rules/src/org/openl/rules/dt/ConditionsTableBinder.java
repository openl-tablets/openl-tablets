package org.openl.rules.dt;

import org.openl.rules.lang.xls.binding.DTColumnsDefinitionType;


/**
 * Binder for conditions table.
 *
 * @author Marat Kamalov
 */
public class ConditionsTableBinder extends ADtColumnsDefinitionTableBinder {

    private static final String DEFAULT_TABLE_NAME_PREFIX = "Conditions: ";

    public ConditionsTableBinder() {
        super(DEFAULT_TABLE_NAME_PREFIX, DTColumnsDefinitionType.CONDITION);
    }

}
