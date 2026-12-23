package org.openl.rules.lang.xls.binding.wrapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.IOpenCast;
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
    private final AbstractContextPropertyInjector[] contextPropertyInjections;

    public ContextPropertiesInjector(IMethodSignature methodSignature,
                                     ICastFactory castFactory,
                                     Map<String, IOpenClass> attributes) {
        var paramTypes = methodSignature.getParameterTypes();
        var i = 0;
        var contextInjections = new LinkedHashMap<String, AbstractContextPropertyInjector>();
        for (IOpenClass paramType : paramTypes) {
            var paramIndex = i;
            for (IOpenField field : contextFields(paramType)) {
                try {
                    contextInjections.put(field.getContextProperty(),
                            createFieldContextPropertyInjection(paramIndex, field, castFactory, attributes));
                } catch (Exception | LinkageError e) {
                    log.debug("Ignored error: ", e);
                }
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
        this.contextPropertyInjections = contextInjections.isEmpty()
                ? null
                : contextInjections.values().toArray(PROPERTY_INJECTIONS);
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

    private static AbstractContextPropertyInjector createParameterContextPropertyInjection(int paramIndex,
                                                                                     IOpenClass type,
                                                                                     String contextProperty,
                                                                                     ICastFactory castFactory,
                                                                                     Map<String, IOpenClass> attributes) {
        return new ParameterContextPropertyInjection(paramIndex,
                contextProperty,
                cast(contextProperty, type, "", castFactory, attributes));
    }

    /**
     * The cast of a value to the type of the attribute of the context it is put in.
     *
     * @param owner names what holds the value in the error of a type mismatch, or is empty
     * @throws IllegalStateException when the context has no such attribute or cannot take a value of the type
     */
    private static IOpenCast cast(String contextProperty,
                                  IOpenClass type,
                                  String owner,
                                  ICastFactory castFactory,
                                  Map<String, IOpenClass> attributes) {
        var contextType = attributes.get(contextProperty);
        if (contextType == null) {
            throw new IllegalStateException("Context property '%s' is not found.".formatted(contextProperty));
        }
        var openCast = castFactory.getCast(type, contextType);
        if (ContextPropertyBinderUtils.isNonValidCastForContextProperty(openCast)) {
            throw new IllegalStateException(
                    "Type mismatch for context property '%s'%s. Cannot convert from '%s' to '%s'.".formatted(
                            contextProperty,
                            owner,
                            type.getName(),
                            contextType.getName()));
        }
        return openCast;
    }

    private static AbstractContextPropertyInjector createFieldContextPropertyInjection(int paramIndex,
                                                                                 IOpenField field,
                                                                                 ICastFactory castFactory,
                                                                                 Map<String, IOpenClass> attributes) {
        var owner = " for field '%s' in class '%s'".formatted(field.getName(), field.getDeclaringClass().getName());
        return new FieldContextPropertyInjection(paramIndex,
                field,
                cast(field.getContextProperty(), field.getType(), owner, castFactory, attributes));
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
