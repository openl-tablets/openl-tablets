package org.openl.rules.dt;

import org.openl.rules.lang.xls.binding.DTColumnsDefinitionType;


/**
 * Binder for conditions table.
 *
 * @author Marat Kamalov
 */
public class ActionsTableBinder extends ADtColumnsDefinitionTableBinder {

    private static final String DEFAULT_TABLE_NAME_PREFIX = "Actions: ";

    public ActionsTableBinder() {
        super(DEFAULT_TABLE_NAME_PREFIX, DTColumnsDefinitionType.ACTION);
    }

}
