package org.openl.types.java;

import java.beans.BeanInfo;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Method;
import java.util.Map;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.ContextProperty;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.ADefaultOpenField;
import org.openl.util.ArrayTool;
import org.openl.util.ClassUtils;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.util.StringUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
@Slf4j
public final class BeanOpenField extends ADefaultOpenField {

    private final PropertyDescriptor descriptor;
    /** The getter of the property, or {@code null} if it is written only. */
    @Getter
    private final @Nullable Method readMethod;
    /** The setter of the property, or {@code null} if it is read only. */
    @Getter
    private final @Nullable Method writeMethod;
    @Getter
    private final String contextProperty;
    private final @Nullable MethodInvoker reader;
    private final @Nullable MethodInvoker writer;

    public static void collectFields(Map<String, IOpenField> map, Class<?> c) {
        try {
            BeanInfo info = Introspector.getBeanInfo(c, c.getSuperclass());
            var pds = info.getPropertyDescriptors();
            for (PropertyDescriptor pd : pds) {
                if (pd.getPropertyType() == null || "class".equals(pd.getName())) {
                    // (int) only method(s)
                    continue;
                }

                var fieldName = resolveFieldName(c, pd);

                var bf = new BeanOpenField(pd);

                if (map.get(fieldName) == null || map.get(fieldName).isStatic()) {
                    map.put(fieldName, bf);
                }
            }
        } catch (Exception | LinkageError t) {
            throw RuntimeExceptionWrapper.wrap(t);
        }
    }

    /**
     * Returns the name of the field declared for the property, renaming the property after it when their cases differ.
     */
    private static String resolveFieldName(Class<?> c, PropertyDescriptor pd) {
        var fieldName = pd.getName();
        try {
            c.getDeclaredField(fieldName);
        } catch (NoSuchFieldException ex) {
            // Catch it
            // if there is no such field => it was
            // named with the first letter as upper case
            //
            try {
                String fname = ClassUtils.capitalize(fieldName);
                var field = c.getDeclaredField(fname);
                // Reset the name
                fieldName = field.getName();
                pd.setName(fieldName);
                log.debug("Error occurred: ", ex);
            } catch (NoSuchFieldException e1) {
                try {
                    // Special case for backward compatibility
                    // when getAB() was generated for 'aB' field name.
                    // In this case Introspector returns 'AB' field name.
                    String fname = StringUtils.uncapitalize(fieldName);
                    var field = c.getDeclaredField(fname);
                    // Reset the name
                    fieldName = field.getName();
                    pd.setName(fieldName);
                    log.debug("Error occurred: ", e1);
                } catch (NoSuchFieldException e) {
                    log.debug("Ignored error: ", e);
                    // It is possible that there is no such field at all
                }
            }

        }
        return fieldName;
    }

    private BeanOpenField(PropertyDescriptor descriptor) {
        this.descriptor = descriptor;
        this.readMethod = descriptor.getReadMethod();
        this.writeMethod = descriptor.getWriteMethod();
        this.reader = readMethod == null ? null : new MethodInvoker(readMethod);
        this.writer = writeMethod == null ? null : new MethodInvoker(writeMethod);
        ContextProperty contextPropertyAnnotation = null;
        if (this.readMethod != null) {
            contextPropertyAnnotation = this.readMethod.getAnnotation(ContextProperty.class);
        }
        this.contextProperty = contextPropertyAnnotation != null ? contextPropertyAnnotation.value() : null;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        try {
            if (target == null) {
                // assuming it is a non static read method.
                return getType().nullObject();
            }
            return reader.invoke(target, ArrayTool.ZERO_OBJECT);
        } catch (Exception ex) {
            throw RuntimeExceptionWrapper.wrap("", ex);
        }
    }

    @Override
    public IOpenClass getDeclaringClass() {
        if (descriptor.getReadMethod() != null) {
            return JavaOpenClass.getOpenClass(readMethod.getDeclaringClass());
        }
        if (descriptor.getWriteMethod() != null) {
            return JavaOpenClass.getOpenClass(writeMethod.getDeclaringClass());
        }
        throw new IllegalStateException("Something is wrong with this bean");
    }

    @Override
    public @Nullable IMemberMetaInfo getInfo() {
        return null;
    }

    @Override
    public String getName() {
        return descriptor.getName();
    }

    @Override
    public IOpenClass getType() {
        return JavaOpenClass.getOpenClass(descriptor.getPropertyType());
    }

    @Override
    public boolean isReadable() {
        return readMethod != null;
    }

    @Override
    public boolean isWritable() {
        return writeMethod != null;
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {
        if (target != null) {
            try {
                writer.invoke(target, new Object[]{value});
            } catch (Exception ex) {
                throw RuntimeExceptionWrapper.wrap("", ex);
            }
        }
    }

    @Override
    public String toString() {
        return getName();
    }

    @Override
    public boolean isContextProperty() {
        return contextProperty != null;
    }
}
