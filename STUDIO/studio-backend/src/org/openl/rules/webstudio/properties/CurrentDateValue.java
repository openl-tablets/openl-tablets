package org.openl.rules.webstudio.properties;

import java.util.Date;

/**
 * Handles current date value of the system.
 *
 * @author DLiauchuk
 */
class CurrentDateValue implements ISystemValue {

    @Override
    public Object getValue() {
        return new Date();
    }

}
