package org.openl.rules.binding;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * The type rules read the properties of a rule as, through {@code $properties} and {@code $dispatchingProperties}:
 * the properties of {@link TableProperties} and the business properties a project declares itself.
 *
 * <p>A project with no business property of its own reads them as {@link TableProperties}.
 *
 * @author Yury Molchan
 */
@NullMarked
final class RulePropertiesOpenClass extends JavaOpenClass {

    private final Map<String, IOpenField> fields;

    private RulePropertiesOpenClass(PropertyDefinitions definitions) {
        super(TableProperties.class);
        var own = new LinkedHashMap<>(super.fieldMap());
        for (var definition : definitions.all()) {
            var declared = own.get(definition.getName());
            // The getter of the class cannot give the codes of a list a project gave to a built-in property
            if (declared == null || declared.getType().getInstanceClass() != definition.getType().getInstanceClass()) {
                own.put(definition.getName(), new PropertyField(this, definition.getName(), definition.getType()));
            }
        }
        this.fields = Map.copyOf(own);
    }

    /** The type of the properties of the rules of a project. */
    static IOpenClass of(PropertyDefinitions definitions) {
        return definitions == PropertyDefinitions.builtIn() ? JavaOpenClass.getOpenClass(TableProperties.class)
                : new RulePropertiesOpenClass(definitions);
    }

    @Override
    protected Map<String, IOpenField> fieldMap() {
        return fields;
    }

    /** A property a project declares: {@link TableProperties} has no getter for it. Rules only read it. */
    private static final class PropertyField extends AOpenField {

        private final IOpenClass declaringClass;

        PropertyField(IOpenClass declaringClass, String name, IOpenClass type) {
            super(name, type);
            this.declaringClass = declaringClass;
        }

        @Override
        public IOpenClass getDeclaringClass() {
            return declaringClass;
        }

        @Override
        public @Nullable Object get(@Nullable Object target, IRuntimeEnv env) {
            return target instanceof TablePropertiesImpl properties ? properties.value(getName()) : null;
        }

        @Override
        public void set(Object target, Object value, IRuntimeEnv env) {
            // The field is read-only.
        }
    }
}
