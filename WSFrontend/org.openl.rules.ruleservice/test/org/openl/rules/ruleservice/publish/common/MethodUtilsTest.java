package org.openl.rules.ruleservice.publish.common;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.annotations.Name;

class MethodUtilsTest {

    public interface Service {
        String greet(@Name("class") String name);
    }

    @Test
    void invalidNameWarningNamesTheServiceClass() throws Exception {
        var method = Service.class.getMethod("greet", String.class);
        var err = new ByteArrayOutputStream();
        var systemErr = System.err;
        // The logging of the unit tests, slf4j-simple, writes to the standard error stream
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        try {
            MethodUtils.getParameterNames(null, method, false);
        } finally {
            System.setErr(systemErr);
        }

        var log = err.toString(StandardCharsets.UTF_8);
        assertTrue(log.contains("'" + Service.class.getTypeName() + ".greet(java.lang.String)'"), log);
    }
}
