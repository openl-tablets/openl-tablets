package org.openl.rules.tbasic.runtime;

import org.openl.binding.impl.ControlSignal;

/**
 * @author User
 */
public class OpenLAlgorithmErrorSignal extends ControlSignal {

    public OpenLAlgorithmErrorSignal(Throwable cause) {
        super(cause);
    }

}
