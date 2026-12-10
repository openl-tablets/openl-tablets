package org.openl.info;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.StdErr;
import org.junitpioneer.jupiter.StdIo;

class OpenLLoggerTest {

    @Test
    @StdIo
    void logsTheSettingsOfABeanWithoutReadingSecretsOrCallingOtherGetters(StdErr err) {
        var dataSource = new DataSourceLike();

        new OpenLLogger() {
            @Override
            protected String getName() {
                return "test";
            }

            @Override
            protected void discover() {
                log("  {} = {}", "jdbc/db", dataSource);
            }
        }.log();

        var output = String.join("\n", err.capturedLines());
        assertTrue(output.contains("url = jdbc:h2:mem:test"), output);
        assertTrue(output.contains("password = ********"), output);
        assertFalse(output.contains("Pa$$w0rd"), output);
        assertFalse(output.contains("connection"), output);
        assertEquals(0, dataSource.connections);
        assertEquals(0, dataSource.passwordReads);
    }

    public static final class DataSourceLike {
        private String url = "jdbc:h2:mem:test";
        private String password = "Pa$$w0rd";
        private int connections;
        private int passwordReads;

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getPassword() {
            passwordReads++;
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public Object getConnection() {
            connections++;
            return new Object();
        }
    }
}
