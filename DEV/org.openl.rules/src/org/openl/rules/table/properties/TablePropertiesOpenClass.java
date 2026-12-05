package org.openl.rules.table.properties;

import java.util.LinkedHashMap;
import java.util.Map;

import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * The type the properties of a table are read as: the properties of {@link TableProperties} and the business
 * properties a project declares itself.
 *
 * @author Yury Molchan
 */
public final class TablePropertiesOpenClass extends JavaOpenClass {

    private final Map<String, IOpenField> fields;

    private TablePropertiesOpenClass(Class<?> javaClass, PropertyDefinitions definitions, FieldFactory factory) {
        super(javaClass);
        var own = new LinkedHashMap<>(super.fieldMap());
        for (var definition : definitions.all()) {
            var declared = own.get(definition.getName());
            // The getter of the class cannot give the codes of a list a project gave to a built-in property
            if (declared == null || declared.getType().getInstanceClass() != definition.getType().getInstanceClass()) {
                own.put(definition.getName(), factory.field(this, definition.getName(), definition.getType()));
            }
        }
        this.fields = Map.copyOf(own);
    }

    /** The type of the properties of the tables of a project. */
    public static IOpenClass of(PropertyDefinitions definitions) {
        return of(TableProperties.class, definitions, PropertyField::new);
    }

    /**
     * The type of a class that reads the properties of a table, with the business properties of a project.
     *
     * @param javaClass the class the built-in properties are read by; it is the type of a project with no business
     *                  property of its own
     * @param factory   makes the field of a property the class cannot read
     */
    public static IOpenClass of(Class<?> javaClass, PropertyDefinitions definitions, FieldFactory factory) {
        return definitions == PropertyDefinitions.builtIn() ? JavaOpenClass.getOpenClass(javaClass)
                : definitions.openClass(javaClass, key -> new TablePropertiesOpenClass(key, definitions, factory));
    }

    /** Makes the field of a property a project declares. */
    @FunctionalInterface
    public interface FieldFactory {
        IOpenField field(IOpenClass declaringClass, String name, IOpenClass type);
    }

    @Override
    protected Map<String, IOpenField> fieldMap() {
        return fields;
    }

    /** The type of a project is itself only: another project declares other properties. */
    @Override
    public boolean equals(Object obj) {
        return this == obj;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this);
    }

    /** A property a project declares: {@link TableProperties} has no getter and no setter for it. */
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
        public Object get(Object target, IRuntimeEnv env) {
            return target == null ? null : ((ITableProperties) target).getPropertyValue(getName());
        }

        @Override
        public boolean isWritable() {
            return true;
        }

        @Override
        public void set(Object target, Object value, IRuntimeEnv env) {
            ((TableProperties) target).setPropertyValue(getName(), value);
        }
    }
}
