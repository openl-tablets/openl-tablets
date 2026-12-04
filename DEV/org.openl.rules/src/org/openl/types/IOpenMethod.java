/*
 * Created on May 9, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types;

/**
 * @author snshor
 */
public interface IOpenMethod extends IOpenMethodHeader, IMethodCaller {
    IOpenMethod[] EMPTY_ARRAY = new IOpenMethod[0];

    /**
     * Says whether the method creates an instance of its declaring class. It does not, unless overridden.
     */
    default boolean isConstructor() {
        return false;
    }

    /**
     * Returns the method to invoke, which is this method itself, unless overridden.
     */
    @Override
    default IOpenMethod getMethod() {
        return this;
    }
}
