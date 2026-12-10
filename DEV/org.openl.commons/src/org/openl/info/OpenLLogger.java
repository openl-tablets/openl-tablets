package org.openl.info;

import java.beans.BeanInfo;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.io.File;
import java.lang.reflect.Array;
import java.net.URI;
import java.net.URL;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import javax.naming.NamingException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

abstract class OpenLLogger {
    private final Logger logger = LoggerFactory.getLogger("OpenL." + getName());

    protected abstract String getName();

    public final void log() {
        if (logger.isInfoEnabled()) {
            try {
                discover();
            } catch (Exception exc) {
                logger.info("##### {} ", exc.toString());
            }
        }
    }

    protected final void log(String text) {
        logger.info(text);
    }

    protected final void log(String text, String... args) {
        logger.info(text, (Object[]) args);
    }

    protected final void log(String text, String arg1) {
        logger.info(text, arg1);
    }

    protected final void log(String text, String arg1, String arg2) {
        logger.info(text, arg1, arg2);
    }

    protected final void log(String text, Object arg1) {
        logSimpleObject(text, arg1);
        logComplexObject(arg1);
    }

    protected final void log(String text, Object arg1, Object arg2) {
        logSimpleObject(text, arg1, arg2);
        logComplexObject(arg2);
    }

    protected abstract void discover() throws NamingException;

    private String toString(Object o) {
        if (o == null) {
            return "<null>";
        } else if (o.getClass().isArray()) {
            var length = Array.getLength(o);
            return "<" + o.getClass().getComponentType().getSimpleName() + "[" + length + "]>";
        } else if (o.getClass().isEnum()) {
            return "<" + o.getClass().getName() + "." + ((Enum<?>) o).name() + "]>";
        }
        return o.toString();
    }

    private void logSimpleObject(String text, Object arg1, Object arg2) {
        if (logger.isInfoEnabled()) {
            logger.info(text, toString(arg1), toString(arg2));
        }
    }

    private void logSimpleObject(String text, Object arg1) {
        if (logger.isInfoEnabled()) {
            logger.info(text, toString(arg1));
        }
    }

    @SuppressWarnings("rawtypes")
    private void logComplexObject(Object value) {
        if (value instanceof Map<?, ?> map) {
            var i = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                logSimpleObject("    '{}' = {}", entry.getKey(), entry.getValue());
                if (i++ >= 50) {
                    log("    #### More than 50 elements");
                    break;
                }
            }
        } else if (value instanceof Collection collection) {
            var i = 0;
            for (Object item : collection) {
                logSimpleObject("    [{}] = {}", i++, item);
                if (i >= 10) {
                    log("    #### More than 10 elements");
                    break;
                }
            }
        } else if (!isSimpleType(value)) {
            logBeanProperties(value);
        }
    }

    /**
     * Logs the settings of a bean: its properties that can be both read and written.
     *
     * <p>A property that cannot be written is no setting, and its getter may do more than read, such as
     * {@code getConnection()} of a data source opening a connection. The value of a secret, such as a password, is
     * masked without being read.
     */
    private void logBeanProperties(Object value) {
        BeanInfo bi;
        try {
            bi = Introspector.getBeanInfo(value.getClass(), Object.class);
        } catch (Exception e) {
            return;
        }
        for (PropertyDescriptor pd : bi.getPropertyDescriptors()) {
            if (pd.getWriteMethod() != null) {
                logBeanProperty(value, pd);
            }
        }
    }

    private void logBeanProperty(Object value, PropertyDescriptor pd) {
        var propName = pd.getName();
        var readMethod = pd.getReadMethod();
        if (isSecret(propName)) {
            log("    {} = ********", propName);
        } else if (readMethod == null) {
            log("    {} = <no access>", propName);
        } else {
            try {
                logSimpleObject("    {} = {}", propName, readMethod.invoke(value));
            } catch (Exception ex) {
                log("    {} = <exception>", propName);
            }
        }
    }

    private static boolean isSecret(String propName) {
        var name = propName.toLowerCase(Locale.ROOT);
        return name.contains("password") || name.contains("secret") || name.contains("credential")
                || name.contains("token");
    }

    private boolean isSimpleType(Object o) {
        if (o == null || o instanceof Number || o instanceof CharSequence || o instanceof Class<?> || o instanceof URL
                || o instanceof URI || o instanceof File || o instanceof Iterable || o instanceof Map) {
            return true;
        }
        var type = o.getClass();
        return type.isArray() || type.isEnum() || type.isAnnotation() || type.isInterface() || type.isPrimitive()
                || type.getName().startsWith("java") || type.getName().startsWith("org.apache.naming");
    }
}
