package org.openl.rules.lang.xls.binding.wrapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.module.ContextPropertyBinderUtils;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.MethodSignature;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

@Slf4j
class ContextPropertiesInjector {
    private static final AbstractContextPropertyInjector[] PROPERTY_INJECTIONS = new AbstractContextPropertyInjector[0];
    /** What the arguments give to the context, the same in every module that takes the rule. */
    private final List<ContextValue> values;
    private final AbstractContextPropertyInjector[] contextPropertyInjections;

    public ContextPropertiesInjector(IMethodSignature methodSignature,
                                     ICastFactory castFactory,
                                     Map<String, IOpenClass> attributes) {
        this(contextValues(methodSignature), castFactory, attributes);
    }

    private ContextPropertiesInjector(List<ContextValue> values,
                                      ICastFactory castFactory,
                                      Map<String, IOpenClass> attributes) {
        this.values = values;
        var contextInjections = new LinkedHashMap<String, AbstractContextPropertyInjector>();
        for (var value : values) {
            try {
                contextInjections.put(value.property(), value.injection(castFactory, attributes));
            } catch (Exception | LinkageError e) {
                if (value.field() == null) {
                    throw e;
                }
                log.debug("Ignored error: ", e);
            }
        }
        this.contextPropertyInjections = contextInjections.isEmpty()
                ? null
                : contextInjections.values().toArray(PROPERTY_INJECTIONS);
    }

    /**
     * The injector of the same rule in another module.
     *
     * <p>The arguments are not searched for the values again. A value is converted as that module converts it: a
     * library the module imports may have a conversion of its own.
     */
    ContextPropertiesInjector in(ICastFactory castFactory, Map<String, IOpenClass> attributes) {
        return values.isEmpty() ? this : new ContextPropertiesInjector(values, castFactory, attributes);
    }

    private static List<ContextValue> contextValues(IMethodSignature methodSignature) {
        var values = new ArrayList<ContextValue>();
        var paramTypes = methodSignature.getParameterTypes();
        for (var i = 0; i < paramTypes.length; i++) {
            for (var field : contextFields(paramTypes[i])) {
                values.add(new ContextValue(i, field, field.getContextProperty(), paramTypes[i]));
            }
            if (methodSignature instanceof MethodSignature signature) {
                var contextParameter = signature.getParameterDeclaration(i).getContextProperty();
                if (contextParameter != null) {
                    values.add(new ContextValue(i, null, contextParameter, paramTypes[i]));
                }
            }
        }
        return List.copyOf(values);
    }

    /**
     * The fields of the type that put their values into the runtime context.
     *
     * <p>A type whose fields cannot be read has none. Neither has a class of the JDK, as only an annotation of OpenL
     * makes a property a context one: its fields are not read at all. Such a class, as {@code Double} or
     * {@code String}, is the type of most of the parameters of the rules.
     */
    private static List<IOpenField> contextFields(IOpenClass type) {
        if (type instanceof JavaOpenClass && ClassUtils.isOfJdk(type.getInstanceClass())) {
            return List.of();
        }
        try {
            return type.getFields().stream().filter(IOpenField::isContextProperty).toList();
        } catch (Exception | LinkageError e) {
            log.debug("Ignored error: ", e);
            return List.of();
        }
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

    /**
     * A value an argument gives to the context: one of its fields, or the argument itself when the field is absent.
     */
    private record ContextValue(int paramIndex,
                                @Nullable IOpenField field,
                                String property,
                                IOpenClass paramType) {

        /**
         * @throws IllegalStateException when the context has no such attribute or cannot take a value of the type
         */
        AbstractContextPropertyInjector injection(ICastFactory castFactory, Map<String, IOpenClass> attributes) {
            var contextType = attributes.get(property);
            if (contextType == null) {
                throw new IllegalStateException("Context property '%s' is not found.".formatted(property));
            }
            var type = field == null ? paramType : field.getType();
            var openCast = castFactory.getCast(type, contextType);
            if (ContextPropertyBinderUtils.isNonValidCastForContextProperty(openCast)) {
                var owner = field == null
                        ? ""
                        : " for field '%s' in class '%s'".formatted(field.getName(),
                                field.getDeclaringClass().getName());
                throw new IllegalStateException(
                        "Type mismatch for context property '%s'%s. Cannot convert from '%s' to '%s'.".formatted(
                                property,
                                owner,
                                type.getName(),
                                contextType.getName()));
            }
            return field == null
                    ? new ParameterContextPropertyInjection(paramIndex, property, openCast)
                    : new FieldContextPropertyInjection(paramIndex, field, openCast);
        }
    }
}
