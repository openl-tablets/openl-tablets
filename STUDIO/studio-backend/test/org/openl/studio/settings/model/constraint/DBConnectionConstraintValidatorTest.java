package org.openl.studio.settings.model.constraint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.util.Properties;
import java.util.logging.Logger;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;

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
        assertEquals("Database error: Incorrect login/password or database does not exist.",
                violation(settings("jdbc:openl-refusing:1045", "sa")));
    }

    @Test
    void givesTheMessageOfTheDriverForAnotherError() {
        assertEquals("Refused with 42", violation(settings("jdbc:openl-refusing:42", "sa")));
    }

    @Test
    void givesTheMessageOfTheDriverAsWritten() {
        var message = "42/{jakarta.validation.constraints.NotNull.message} ${1 + 1} \\{x\\}";

        assertEquals("Refused with " + message, violation(settings("jdbc:openl-refusing:" + message, "sa")));
    }

    @Test
    void tellsAUrlNoDriverReads() {
        assertFalse(violation(settings("jdbc:openl-unknown:db", "sa")).isBlank());
    }

    /** Validates the settings as Studio does and gives the message of the only violation. */
    private static String violation(DBSettings settings) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var violations = factory.getValidator().validate(settings);
            assertEquals(1, violations.size(), violations::toString);
            return violations.stream().map(ConstraintViolation::getMessage).findFirst().orElseThrow();
        }
    }

    /** Refuses every connection with the error code the address ends with, before an optional {@code /} text. */
    private static final class RefusingDriver implements Driver {

        private static final String PREFIX = "jdbc:openl-refusing:";

        @Override
        public Connection connect(String url, Properties info) throws SQLException {
            if (!acceptsURL(url)) {
                return null;
            }
            var details = url.substring(PREFIX.length());
            var code = details.split("/", 2)[0];
            throw new SQLException("Refused with " + details, "28000", Integer.parseInt(code));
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
