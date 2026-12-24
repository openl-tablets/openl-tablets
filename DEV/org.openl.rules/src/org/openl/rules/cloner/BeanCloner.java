package org.openl.rules.cloner;

import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * This cloner use Java Bean introspection to get public properties and fields, and using them to copy data to the
 * new created Java Bean instance.
 *
 * @author Yury Molchan
 */
class BeanCloner<T> implements ICloner<T> {

    private final Map<String, GetSetter> fields = new HashMap<>();
    /** The constructor without parameters, or null when the class has none. */
    private final @Nullable Constructor<T> constructor;

    BeanCloner(Class<T> clazz) {
        constructor = defaultConstructor(clazz);
        var allFields = clazz.getFields();
        for (var field : allFields) {
            var modifiers = field.getModifiers();
            if (!Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers)) {
                this.fields.put(field.getName(), new FieldGetSetter(field));
            }
        }

        try {
            var beanInfo = Introspector.getBeanInfo(clazz);
            var props = beanInfo.getPropertyDescriptors();
            for (var prop : props) {
                if (fields.containsKey(prop.getName())) {
                    // Ignore, let's use public field for cloning
                } else if (prop.getReadMethod() != null && prop.getWriteMethod() != null) {
                    this.fields.put(prop.getName(), new PropertyGetSetter(prop.getReadMethod(), prop.getWriteMethod()));
                } else if ("class".equals(prop.getName())) {
                    // The special case when a 'class' property is defined in the OpenL Datatype
                    putClassProperty(clazz, prop.getName());
                }
            }
        } catch (IntrospectionException e) {
            throw new IllegalStateException(e);
        }
    }

    private void putClassProperty(Class<T> clazz, String name) {
        try {
            var getter = clazz.getMethod("getClass");
            var returnType = getter.getReturnType();
            if (!Class.class.equals(returnType)) {
                var setter = clazz.getMethod("setClass", returnType);
                this.fields.put(name, new PropertyGetSetter(getter, setter));
            }
        } catch (NoSuchMethodException ignore) {
            // a 'class' property without an accessor pair is not cloned
        }
    }

    private static <T> @Nullable Constructor<T> defaultConstructor(Class<T> clazz) {
        try {
            return clazz.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    @Override
    public Object getInstance(Object source) {
        if (constructor == null) {
            throw new IllegalArgumentException(notCloned(source));
        }
        try {
            return constructor.newInstance();
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            throw new IllegalArgumentException(notCloned(source), e);
        }
    }

    private static String notCloned(Object source) {
        return source.getClass().getName() + " bean is non-public or haven't the default constructor.";
    }

    @Override
    public void clone(T source, UnaryOperator<Object> cloner, T target) {
        for (var field : fields.values()) {
            try {
                var fieldObject = field.get(source);
                var res = cloner.apply(fieldObject);
                field.set(target, res);
            } catch (IllegalAccessException | InvocationTargetException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    interface GetSetter {
        void set(Object target, Object value) throws InvocationTargetException, IllegalAccessException;

        Object get(Object source) throws InvocationTargetException, IllegalAccessException;
    }

    @RequiredArgsConstructor
    static class FieldGetSetter implements GetSetter {

        private final Field field;

        // The public field belongs to a bean class known only at runtime, so only reflection can write it.
        @SuppressWarnings("java:S3011")
        @Override
        public void set(Object target, Object value) throws IllegalAccessException {
            field.set(target, value);
        }

        @Override
        public Object get(Object source) throws IllegalAccessException {
            return field.get(source);
        }
    }

    @RequiredArgsConstructor
    static class PropertyGetSetter implements GetSetter {
        private final Method getter;
        private final Method setter;

        @Override
        public void set(Object target, Object value) throws InvocationTargetException, IllegalAccessException {
            setter.invoke(target, value);
        }

        @Override
        public Object get(Object source) throws InvocationTargetException, IllegalAccessException {
            return getter.invoke(source);
        }
    }
}
