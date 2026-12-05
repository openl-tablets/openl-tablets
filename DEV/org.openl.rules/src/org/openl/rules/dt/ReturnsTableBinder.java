package org.openl.rules.dt;

import org.openl.rules.lang.xls.binding.DTColumnsDefinitionType;


/**
 * Binder for returns table.
 *
 * @author Marat Kamalov
 */
public class ReturnsTableBinder extends ADtColumnsDefinitionTableBinder {

    private static final String DEFAULT_TABLE_NAME_PREFIX = "Returns: ";

    public ReturnsTableBinder() {
        super(DEFAULT_TABLE_NAME_PREFIX, DTColumnsDefinitionType.RETURN);
    }

}
