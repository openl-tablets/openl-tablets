package org.openl.info;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Hashtable;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.spi.InitialContextFactory;

import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.SetSystemProperty;
import org.junitpioneer.jupiter.StdErr;
import org.junitpioneer.jupiter.StdIo;

class JndiLoggerTest {

    private static volatile boolean closed;

    @Test
    @StdIo
    @SetSystemProperty(key = Context.INITIAL_CONTEXT_FACTORY, value = "org.openl.info.JndiLoggerTest$Factory")
    void closesTheContextItLogs(StdErr err) {
        closed = false;

        new JndiLogger().log();

        var output = String.join("\n", err.capturedLines());
        assertTrue(output.contains("root = [Empty] value"), output);
        assertTrue(closed);
    }

    public static final class Factory implements InitialContextFactory {
        @Override
        public Context getInitialContext(Hashtable<?, ?> environment) {
            return (Context) Proxy.newProxyInstance(Context.class.getClassLoader(),
                new Class<?>[] { Context.class },
                (proxy, method, args) -> switch (method.getName()) {
                    case "getNameInNamespace" -> "root";
                    case "list" -> emptyEnumeration();
                    case "lookup" -> "value";
                    case "close" -> {
                        closed = true;
                        yield null;
                    }
                    default -> null;
                });
        }

        private static NamingEnumeration<?> emptyEnumeration() {
            var empty = Collections.emptyEnumeration();
            return (NamingEnumeration<?>) Proxy.newProxyInstance(NamingEnumeration.class.getClassLoader(),
                new Class<?>[] { NamingEnumeration.class },
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasMore", "hasMoreElements" -> false;
                    case "next", "nextElement" -> empty.nextElement();
                    default -> null;
                });
        }
    }
}
