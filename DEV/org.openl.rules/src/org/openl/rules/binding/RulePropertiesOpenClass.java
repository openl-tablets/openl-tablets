package org.openl.rules.binding;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.TablePropertiesOpenClass;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AOpenField;
import org.openl.vm.IRuntimeEnv;

/**
 * The type rules read the properties of a rule as, through {@code $properties} and {@code $dispatchingProperties}:
 * the properties of {@link TableProperties} and the business properties a project declares itself.
 *
 * <p>A project with no business property of its own reads them as {@link TableProperties}.
 *
 * @author Yury Molchan
 */
// Sonar reads the annotation of the class as one of its nested classes too.
@SuppressWarnings("java:S6665")
@NullMarked
final class RulePropertiesOpenClass {

    private RulePropertiesOpenClass() {
    }

    /** The type of the properties of the rules of a project. */
    static IOpenClass of(PropertyDefinitions definitions) {
        return TablePropertiesOpenClass.of(TableProperties.class, definitions, PropertyField::new);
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
