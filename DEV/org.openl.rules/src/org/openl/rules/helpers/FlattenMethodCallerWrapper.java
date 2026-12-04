package org.openl.rules.helpers;

import java.util.Arrays;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.cast.JavaIdentityCast;
import org.openl.binding.impl.cast.MethodCallerWrapper;
import org.openl.binding.impl.cast.MethodDetailsMethodCaller;
import org.openl.binding.impl.method.AutoCastableResultOpenMethod;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;
import org.openl.util.OpenClassUtils;

/**
 * Implementation of {@link MethodCallerWrapper} for flatten method from {@link RulesUtils}.
 * <p>
 * The flattened array has the closest common element type of the arguments, see
 * {@link OpenClassUtils#findClosestElementClass}: {@code int[][]} gives {@code int[]}, and an {@code int[]} with an
 * {@code Integer[]} gives {@code Integer[]}.
 */
public class FlattenMethodCallerWrapper implements MethodCallerWrapper {

    @Override
    public IMethodCaller handle(IMethodCaller methodCaller,
                                JavaOpenMethod javaOpenMethod,
                                IOpenClass[] callParams,
                                ICastFactory castFactory) {
        final int[] dims = new int[callParams.length];
        IOpenClass[] rootComponentClasses = new IOpenClass[callParams.length];
        for (var i = 0; i < callParams.length; i++) {
            var g = callParams[i];
            var dim = 0;
            while (g.isArray()) {
                g = g.getComponentClass();
                dim++;
            }
            rootComponentClasses[i] = g;
            dims[i] = dim;
        }
        var element = OpenClassUtils.findClosestElementClass(castFactory, Arrays.asList(rootComponentClasses));
        final var t = element == null ? JavaOpenClass.OBJECT : element;
        final IOpenCast[] openCasts = new IOpenCast[callParams.length];
        for (var i = 0; i < callParams.length; i++) {
            openCasts[i] = castFactory.getCast(rootComponentClasses[i], t);
        }
        final var flattenMethodDetails = new FlattenMethodDetails(t.getArrayType(1), dims, openCasts);
        return new AutoCastableResultOpenMethod(new MethodDetailsMethodCaller(methodCaller, e -> flattenMethodDetails),
                t.getArrayType(1),
                JavaIdentityCast.NO_CAST);
    }

}
