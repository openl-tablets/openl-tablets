/*
 * Created on Nov 7, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.dt.element;

import lombok.RequiredArgsConstructor;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class DecisionValue {

    public static final DecisionValue FALSE_VALUE = new DecisionValue(false);
    public static final DecisionValue TRUE_VALUE = new DecisionValue(true);
    public static final DecisionValue NxA_VALUE = new DecisionValue(true);

    private final boolean booleanValue;

    public boolean getBooleanValue() {
        return booleanValue;
    }

}
