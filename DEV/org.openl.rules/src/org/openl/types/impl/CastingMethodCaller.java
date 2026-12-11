/*
 * Created on May 26, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.impl;

import org.openl.binding.impl.cast.IOpenCast;
import org.openl.types.IOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class CastingMethodCaller extends MethodCaller {

    private final IOpenCast[] casts;

    public CastingMethodCaller(IOpenMethod method, IOpenCast[] cast) {
        super(method);
        this.casts = cast;
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        var newParams = new Object[params.length];
        convert(params, newParams, env);
        return getMethod().invoke(target, newParams, env);
    }

    /**
     * Calls the method with arguments made for this call only.
     *
     * <p>The arguments are converted in the given array, not in a copy of it, so the array holds the converted
     * values afterwards. The caller passes an array nothing else refers to and reads it no more.
     */
    public Object invokeWithOwnArguments(Object target, Object[] params, IRuntimeEnv env) {
        convert(params, params, env);
        return getMethod().invoke(target, params, env);
    }

    private void convert(Object[] params, Object[] converted, IRuntimeEnv env) {
        for (var i = 0; i < params.length; i++) {
            var cast = casts[i];
            converted[i] = cast == null ? params[i] : cast.convert(params[i], env);
        }
    }
}
