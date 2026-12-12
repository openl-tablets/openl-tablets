package org.openl.info;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;

import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.StdErr;
import org.junitpioneer.jupiter.StdIo;

class ClasspathLoggerTest {

    @Test
    @StdIo
    void logsTheClasspathOfTheApplicationClassLoader(StdErr err) {
        new ClasspathLogger().log();

        var output = String.join("\n", err.capturedLines());
        for (var entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            assertTrue(output.contains("  " + entry), output);
        }
    }
}
