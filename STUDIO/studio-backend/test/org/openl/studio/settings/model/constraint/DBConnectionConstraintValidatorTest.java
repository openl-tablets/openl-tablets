package org.openl.studio.settings.model.constraint;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.util.Properties;
import java.util.logging.Logger;
import jakarta.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.webstudio.web.admin.DBSettings;

/**
 * Checks the database settings by connecting to the database, and explains a refused connection.
 */
class DBConnectionConstraintValidatorTest {

    private final DBConnectionConstraintValidator validator = new DBConnectionConstraintValidator();
    private final ConstraintValidatorContext ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
    private final Driver refusing = new RefusingDriver();

    @BeforeEach
    void setUp() throws SQLException {
        DriverManager.registerDriver(refusing);
    }

    @AfterEach
    void tearDown() throws SQLException {
        DriverManager.deregisterDriver(refusing);
    }

    private static DBSettings settings(String url, String user) {
        var settings = new DBSettings();
        settings.setUrl(url);
        settings.setUser(user);
        settings.setPassword("secret");
        return settings;
    }

    @Test
    void leavesEmptySettingsToTheOtherChecks() {
        assertTrue(validator.isValid(settings(" ", null), ctx));
        verifyNoInteractions(ctx);
    }

    @Test
    void acceptsADatabaseItConnectsTo() {
        assertTrue(validator.isValid(settings("jdbc:h2:mem:db-connection-check", "sa"), ctx));
        assertTrue(validator.isValid(settings("jdbc:h2:mem:db-connection-check", null), ctx));
        verifyNoInteractions(ctx);
    }

    @Test
    void explainsAKnownErrorOfTheDatabase() {
        assertFalse(validator.isValid(settings("jdbc:openl-refusing:1045", "sa"), ctx));

        verify(ctx).disableDefaultConstraintViolation();
        verify(ctx).buildConstraintViolationWithTemplate(
                "Database error: Incorrect login/password or database does not exist.");
    }

    @Test
    void givesTheMessageOfTheDriverForAnotherError() {
        assertFalse(validator.isValid(settings("jdbc:openl-refusing:42", "sa"), ctx));

        verify(ctx).buildConstraintViolationWithTemplate("Refused with 42");
    }

    @Test
    void tellsAUrlNoDriverReads() {
        assertFalse(validator.isValid(settings("jdbc:openl-unknown:db", "sa"), ctx));

        verify(ctx).buildConstraintViolationWithTemplate(anyString());
    }

    /** Refuses every connection with the error code the address ends with. */
    private static final class RefusingDriver implements Driver {

        private static final String PREFIX = "jdbc:openl-refusing:";

        @Override
        public Connection connect(String url, Properties info) throws SQLException {
            if (!acceptsURL(url)) {
                return null;
            }
            var code = url.substring(PREFIX.length());
            throw new SQLException("Refused with " + code, "28000", Integer.parseInt(code));
        }

        @Override
        public boolean acceptsURL(String url) {
            return url.startsWith(PREFIX);
        }

        @Override
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }

        @Override
        public int getMajorVersion() {
            return 1;
        }

        @Override
        public int getMinorVersion() {
            return 0;
        }

        @Override
        public boolean jdbcCompliant() {
            return false;
        }

        @Override
        public Logger getParentLogger() {
            return Logger.getGlobal();
        }
    }
}
