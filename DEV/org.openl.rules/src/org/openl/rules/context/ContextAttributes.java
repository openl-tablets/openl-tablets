package org.openl.rules.context;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.def.ValueTypes;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.ValueType;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * The attributes of the runtime context of a project: the built-in ones and those of the dimensions the project
 * declares itself.
 *
 * <p>A label is compared with no call, so it gives no attribute. A value of a list of a project is kept as its
 * code.
 *
 * @author Yury Molchan
 */
// Sonar reads the annotation of the class as one of its nested classes too.
@SuppressWarnings("java:S6665")
@NullMarked
public final class ContextAttributes {

    private static final Object TYPES = new Object();

    private ContextAttributes() {
    }

    /** The Java type of each attribute of the context of a model, by the name of the attribute. */
    static Map<String, Class<?>> of(PropertyModel model) {
        if (model == PropertyModel.builtIn()) {
            return DefaultRulesRuntimeContext.CONTEXT_PROPERTIES;
        }
        return model.derived(ContextAttributes.class, () -> attributes(model));
    }

    private static Map<String, Class<?>> attributes(PropertyModel model) {
        var attributes = new TreeMap<>(DefaultRulesRuntimeContext.CONTEXT_PROPERTIES);
        model.dimensions()
            .stream()
            .filter(dimension -> !dimension.isLabel() && (isCodes(dimension) || !attributes.containsKey(dimension.name())))
            .forEach(dimension -> attributes.put(dimension.name(), dimension.type().getJavaType()));
        return Collections.unmodifiableMap(attributes);
    }

    /**
     * The types of the attributes of the context of the project a compilation is run for, by its external
     * parameters.
     *
     * @see #types(PropertyModel)
     */
    public static Map<String, IOpenClass> types(@Nullable Map<String, Object> externalParams) {
        return types(externalParams != null && externalParams
            .get(PropertyModel.EXTERNAL_PARAMETER) instanceof PropertyModel model ? model : PropertyModel.builtIn());
    }

    /**
     * The type a context of a model is filled as, in the {@code _context_} columns of a Test table: the attributes
     * of {@link DefaultRulesRuntimeContext} and those the project declares itself.
     */
    public static IOpenClass openClass(PropertyModel model) {
        return model == PropertyModel.builtIn() ? JavaOpenClass.getOpenClass(DefaultRulesRuntimeContext.class)
                : model.derived(ContextOpenClass.class, () -> new ContextOpenClass(model));
    }

    /**
     * The types the rules see the attributes of the context of a model as, by their names: an attribute of a list
     * of values a project declares is of the value type of the list, such as {@code Channel} or {@code Country}.
     *
     * <p>A Datatype field and a parameter marked {@code : context.<name>}, {@code modifyContext} and the dispatcher
     * table take an attribute by this type.
     */
    public static Map<String, IOpenClass> types(PropertyModel model) {
        return model == PropertyModel.builtIn() ? BuiltIn.TYPES : model.derived(TYPES, () -> typesOf(model));
    }

    private static Map<String, IOpenClass> typesOf(PropertyModel model) {
        var context = openClass(model);
        var types = new LinkedHashMap<String, IOpenClass>();
        of(model).keySet().forEach(name -> types.put(name, context.getField(name).getType()));
        return Collections.unmodifiableMap(types);
    }

    /** The types of the built-in attributes, which every project without a business property of its own shares. */
    private static final class BuiltIn {
        static final Map<String, IOpenClass> TYPES = typesOf(PropertyModel.builtIn());
    }

    /**
     * The type the rules of a model read a context as, with {@code getContext()} and {@code emptyContext()}: the
     * interface of the context, or the type of the model that adds the attributes of the project.
     */
    public static IOpenClass ruleType(PropertyModel model) {
        return model == PropertyModel.builtIn() ? JavaOpenClass.getOpenClass(IRulesRuntimeContext.class)
                : openClass(model);
    }

    /** Whether the attribute holds a code of a list a project gave in place of a built-in one. */
    private static boolean isCodes(Dimension dimension) {
        return dimension.type() == ValueType.ENUM && dimension.ownList();
    }


    private static final class ContextOpenClass extends JavaOpenClass {

        private final Map<String, IOpenField> fields;

        ContextOpenClass(PropertyModel model) {
            super(DefaultRulesRuntimeContext.class);
            var own = new TreeMap<>(super.fieldMap());
            of(model).forEach((name, type) -> {
                // The typed accessor of the context cannot take a code of a list of the project
                if (!own.containsKey(name) || type != DefaultRulesRuntimeContext.CONTEXT_PROPERTIES.get(name)) {
                    own.put(name, new AttributeField(this, name, type(model, name, type)));
                }
            });
            this.fields = Map.copyOf(own);
        }

        /** The type of a project is itself only: another project declares other attributes. */
        @Override
        public boolean equals(Object obj) {
            return this == obj;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }

        /** The value type of the list of the project the attribute takes its values from, or its Java type. */
        private static IOpenClass type(PropertyModel model, String name, Class<?> javaType) {
            var dimension = model.dimension(name);
            var valueType = dimension == null ? null
                    : PropertyDefinitions.of(model).valueType(ValueTypes.name(dimension));
            return valueType != null ? valueType : JavaOpenClass.getOpenClass(javaType);
        }

        @Override
        protected Map<String, IOpenField> fieldMap() {
            return fields;
        }
    }

    /** An attribute a project declares: the context has no getter and no setter for it. */
    private static final class AttributeField extends AOpenField {

        private final IOpenClass declaringClass;

        AttributeField(IOpenClass declaringClass, String name, IOpenClass type) {
            super(name, type);
            this.declaringClass = declaringClass;
        }

        @Override
        public IOpenClass getDeclaringClass() {
            return declaringClass;
        }

        @Override
        public @Nullable Object get(@Nullable Object target, IRuntimeEnv env) {
            return target == null ? null : ((IRulesRuntimeContext) target).getValue(getName());
        }

        @Override
        public boolean isWritable() {
            return true;
        }

        @Override
        public void set(Object target, @Nullable Object value, IRuntimeEnv env) {
            ((IRulesRuntimeContext) target).setValue(getName(), value);
        }
    }
}
