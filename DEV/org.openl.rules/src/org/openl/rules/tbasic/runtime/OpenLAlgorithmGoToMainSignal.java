package org.openl.rules.tbasic.runtime;

import lombok.Getter;

import org.openl.binding.impl.ControlSignal;

/**
 * Signal is used when executed GOTO operation from subroutine to main.
 *
 * @author User
 */

@SuppressWarnings("serial")
public class OpenLAlgorithmGoToMainSignal extends ControlSignal {

    @Getter
    private final String label;

    /**
     * Create an instance of <code>OpenLAlgorithmGoToMainSignal</code> initialized with label to jump.
     */
    public OpenLAlgorithmGoToMainSignal(String label) {
        this.label = label;
    }
}
