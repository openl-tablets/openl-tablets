package org.openl.rules.lang.xls.binding.wrapper;

import java.util.LinkedHashMap;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.EnumToStringCast;
import org.openl.binding.impl.cast.StringToEnumCast;
import org.openl.binding.impl.module.ContextPropertyBinderUtils;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.MethodSignature;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

@Slf4j
class ContextPropertiesInjector {
    private static final AbstractContextPropertyInjector[] PROPERTY_INJECTIONS = new AbstractContextPropertyInjector[0];
    private final AbstractContextPropertyInjector[] contextPropertyInjections;

    public ContextPropertiesInjector(IMethodSignature methodSignature,
                                     ICastFactory castFactory,
                                     Map<String, Class<?>> attributes) {
        var paramTypes = methodSignature.getParameterTypes();
        var i = 0;
        var contextInjections = new LinkedHashMap<String, AbstractContextPropertyInjector>();
        for (IOpenClass paramType : paramTypes) {
            var paramIndex = i;
            try {
                paramType.getFields()
                        .stream()
                        .filter(IOpenField::isContextProperty)
                        .forEach(field -> contextInjections.put(field.getContextProperty(),
                                createFieldContextPropertyInjection(paramIndex, field, castFactory, attributes)));
            } catch (Exception | LinkageError e) {
                log.debug("Ignored error: ", e);
            }
            if (methodSignature instanceof MethodSignature signature) {
                var contextParameter = signature.getParameterDeclaration(i)
                        .getContextProperty();
                if (contextParameter != null) {
                    contextInjections.put(contextParameter,
                            createParameterContextPropertyInjection(paramIndex,
                                    methodSignature.getParameterType(i),
                                    contextParameter,
                                    castFactory,
                                    attributes));
                }
            }
            i++;
        }
        this.contextPropertyInjections = !contextInjections.isEmpty()
                ? contextInjections.values()
                .toArray(PROPERTY_INJECTIONS)
                : null;
    }

    private static AbstractContextPropertyInjector createParameterContextPropertyInjection(int paramIndex,
                                                                                     IOpenClass type,
                                                                                     String contextProperty,
                                                                                     ICastFactory castFactory,
                                                                                     Map<String, Class<?>> attributes) {
        Class<?> contextType = attributes.get(contextProperty);
        if (contextType == null) {
            throw new IllegalStateException("Context property '%s' is not found.".formatted(contextProperty));
        }
        IOpenClass contextTypeOpenClass = JavaOpenClass.getOpenClass(contextType);
        var openCast = castFactory.getCast(type, contextTypeOpenClass);
        if (openCast == null || !openCast
                .isImplicit() && !(openCast instanceof EnumToStringCast) && !(openCast instanceof StringToEnumCast)) {
            throw new IllegalStateException(
                    "Type mismatch for context property '%s'. Cannot convert from '%s' to '%s'.".formatted(
                            contextProperty,
                            type.getName(),
                            contextTypeOpenClass.getName()));
        }
        return new ParameterContextPropertyInjection(paramIndex, contextProperty, openCast);
    }

    private static AbstractContextPropertyInjector createFieldContextPropertyInjection(int paramIndex,
                                                                                 IOpenField field,
                                                                                 ICastFactory castFactory,
                                                                                 Map<String, Class<?>> attributes) {
        Class<?> contextType = attributes.get(field.getContextProperty());
        if (contextType == null) {
            throw new IllegalStateException(
                    "Context property '%s' is not found.".formatted(field.getContextProperty()));
        }
        IOpenClass contextTypeOpenClass = JavaOpenClass.getOpenClass(contextType);
        var openCast = castFactory.getCast(field.getType(), contextTypeOpenClass);
        if (ContextPropertyBinderUtils.isNonValidCastForContextProperty(openCast)) {
            throw new IllegalStateException("""
                    Type mismatch for context property '%s' for field '%s' in class '%s'. \
                    Cannot convert from '%s' to '%s'.""".formatted(
                    field.getContextProperty(),
                    field.getName(),
                    field.getDeclaringClass().getName(),
                    field.getType().getName(),
                    contextTypeOpenClass.getName()));
        }
        return new FieldContextPropertyInjection(paramIndex, field, openCast);
    }

    public boolean push(Object[] params, IRuntimeEnv env, SimpleRuntimeEnv simpleRuntimeEnv) {
        if (contextPropertyInjections != null) {
            IRulesRuntimeContext rulesRuntimeContext = null;
            for (AbstractContextPropertyInjector contextPropertiesInjector : contextPropertyInjections) {
                rulesRuntimeContext = contextPropertiesInjector
                        .inject(params, env, simpleRuntimeEnv, rulesRuntimeContext);
            }
            if (rulesRuntimeContext != null) {
                env.pushContext(rulesRuntimeContext);
                return true;
            }
            return false;
        }
        return false;
    }

    public void pop(SimpleRuntimeEnv env) {
        env.popContext();
    }
}
