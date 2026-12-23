package org.openl.rules.helpers;

import java.util.Objects;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.MethodCallerWrapper;
import org.openl.binding.impl.method.AutoCastableResultOpenMethod;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.impl.StaticDomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;

/**
 * Gives a call of {@code getValues} of {@link RulesUtils} the type of its result: an array of the base type of the
 * vocabulary.
 */
public class GetValuesMethodCallerWrapper implements MethodCallerWrapper {

    @Override
    public IMethodCaller handle(IMethodCaller methodCaller,
                                JavaOpenMethod javaOpenMethod,
                                IOpenClass[] callParams,
                                ICastFactory castFactory) {

        var vocabulary = ((StaticDomainOpenClass) callParams[0]).getDelegate();
        var valueType = Objects.requireNonNull(vocabulary.getInstanceClass(),
                () -> "Vocabulary '%s' has no base type".formatted(vocabulary.getName()));
        IOpenClass arrayType = JavaOpenClass.getOpenClass(valueType.arrayType());
        var cast = castFactory.getCast(javaOpenMethod.getType(), arrayType);
        return cast == null ? methodCaller : new AutoCastableResultOpenMethod(methodCaller, arrayType, cast);
    }
}
