package org.openl.rules.webstudio.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.function.Consumer;
import jakarta.validation.ConstraintViolationException;

import net.ttddyy.dsproxy.QueryCount;
import net.ttddyy.dsproxy.QueryCountHolder;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.security.UserExternalFlags;
import org.openl.rules.security.UserExternalFlags.Feature;
import org.openl.rules.webstudio.service.config.UserManagementConfiguration;
import org.openl.studio.common.exception.NotFoundException;

@SpringJUnitConfig(classes = {DBTestConfiguration.class,
        UserManagementConfiguration.class,
        AclServiceTestConfiguration.class})
@TestPropertySource(properties = {"db.url = jdbc:h2:mem:temp;DB_CLOSE_DELAY=-1",
        "db.user =",
        "db.password =",
        "db.maximumPoolSize = 3"})
class UserManagementTest {

    @Autowired
    private UserManagementService userService;

    @Autowired
    @Qualifier("flywayDBReset")
    private Flyway flywayDBReset;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        // Reset all changes where done while testing
        flywayDBReset.clean();
        flywayDBReset.migrate();
        QueryCountHolder.clear();
    }

    @Test
    void testInitialization() {
        userService.addUser("jdoe", "John", "Doe", "qwerty", "jdoe@test", "John Doe");
        assertTrue(userService.existsByName("jdoe"));
        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        assertEquals(1, queryCount.getSelect());
        assertEquals(1, queryCount.getInsert());
        assertEquals(2, queryCount.getTotal());
    }

    /** Every request reads the details, so they take one query, without the groups of the user. */
    @Test
    void readsTheDetailsOfAUserInOneQuery() {
        userService.addUser("jdoe", "John", "Doe", "qwerty", "jdoe@test", "John Doe");
        QueryCountHolder.clear();

        var user = userService.getUserDetails("jdoe");

        assertNotNull(user);
        assertEquals("jdoe@test", user.getEmail());
        assertEquals("John Doe", user.getDisplayName());
        assertEquals(1, QueryCountHolder.getGrandTotal().getTotal());
        assertNull(userService.getUserDetails("nobody"));
    }

    @Test
    void testSaveUser() {
        userService.addUser("jdoe", "John", "Doe", "qwerty", "jdoe@test", "John Doe");
        var user = userService.getUser("jdoe");
        assertNotNull(user);
        assertEquals("jdoe", user.getUsername());
        assertEquals("John", user.getFirstName());
        assertEquals("Doe", user.getLastName());
        assertTrue(passwordEncoder.matches("qwerty", user.getPassword()));
        assertEquals("jdoe@test", user.getEmail());
        assertEquals("John Doe", user.getDisplayName());
        assertTrue(user.getAuthorities().isEmpty());
        assertFalse(user.getExternalFlags().isEmailExternal());
        assertFalse(user.getExternalFlags().isDisplayNameExternal());
        assertFalse(user.getExternalFlags().isFirstNameExternal());
        assertFalse(user.getExternalFlags().isLastNameExternal());
        assertFalse(user.getExternalFlags().isEmailVerified());
        final var expectedFeatures = UserExternalFlags.builder().getRawFeatures();
        assertEquals(expectedFeatures, UserExternalFlags.builder(user.getExternalFlags()).getRawFeatures());
        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        assertEquals(2, queryCount.getSelect());
        assertEquals(1, queryCount.getInsert());
        assertEquals(3, queryCount.getTotal());
    }

    @Test
    void testRecordLastLoginTime() {
        userService.addUser("jdoe", "John", "Doe", "qwerty", "jdoe@test", "John Doe");
        assertNull(userService.getUser("jdoe").getLastLoginTime());

        var before = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        userService.recordLastLoginTime("jdoe");

        var lastLoginTime = userService.getUser("jdoe").getLastLoginTime();
        assertNotNull(lastLoginTime);
        assertFalse(lastLoginTime.isBefore(before));
    }

    @Test
    void testRecordLastLoginTimeForUnknownUser() {
        userService.recordLastLoginTime("unknown");
        assertNull(userService.getUser("unknown"));
    }

    @Test
    void updateOfAUserDeletedMeanwhileIsNotFound() {
        var error = assertThrows(NotFoundException.class,
                () -> userService.updateUserData("unknown", "John", "Doe", null, "jdoe@test", "John Doe", false));
        assertEquals("openl.error.404.users.message", error.getErrorCode());
    }

    @Test
    void testSyncNewUser() {
        userService.syncUserData("jdoe", "John", "Doe", "jdoe@test", "John Doe");
        var user = userService.getUser("jdoe");
        assertNotNull(user);
        assertEquals("jdoe", user.getUsername());
        assertEquals("John", user.getFirstName());
        assertEquals("Doe", user.getLastName());
        assertNull(user.getPassword());
        assertEquals("jdoe@test", user.getEmail());
        assertEquals("John Doe", user.getDisplayName());
        assertTrue(user.getAuthorities().isEmpty());
        assertTrue(user.getExternalFlags().isEmailExternal());
        assertTrue(user.getExternalFlags().isDisplayNameExternal());
        assertTrue(user.getExternalFlags().isFirstNameExternal());
        assertTrue(user.getExternalFlags().isLastNameExternal());
        assertTrue(user.getExternalFlags().isEmailVerified());
        final var expectedFeatures = UserExternalFlags.builder()
                .withFeature(Feature.EXTERNAL_DISPLAY_NAME)
                .withFeature(Feature.EXTERNAL_LAST_NAME)
                .withFeature(Feature.EXTERNAL_FIRST_NAME)
                .withFeature(Feature.EXTERNAL_EMAIL)
                .withFeature(Feature.EMAIL_VERIFIED)
                .getRawFeatures();
        assertEquals(expectedFeatures, UserExternalFlags.builder(user.getExternalFlags()).getRawFeatures());
        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        assertEquals(4, queryCount.getSelect());
        assertEquals(1, queryCount.getInsert());
        assertEquals(5, queryCount.getTotal());
    }

    @Test
    void testSyncUser() {
        userService.addUser("jdoe", "John", "Doe", "qwerty", "jdoe@test", "John Doe");
        userService.syncUserData("jdoe", "John2", "Doe3", "jdoe@test4", "John Doe5");
        var user = userService.getUser("jdoe");
        assertNotNull(user);
        assertEquals("jdoe", user.getUsername());
        assertEquals("John2", user.getFirstName());
        assertEquals("Doe3", user.getLastName());
        assertNull(user.getPassword());
        assertEquals("jdoe@test4", user.getEmail());
        assertEquals("John Doe5", user.getDisplayName());
        assertTrue(user.getAuthorities().isEmpty());
        assertTrue(user.getExternalFlags().isEmailExternal());
        assertTrue(user.getExternalFlags().isDisplayNameExternal());
        assertTrue(user.getExternalFlags().isFirstNameExternal());
        assertTrue(user.getExternalFlags().isLastNameExternal());
        assertTrue(user.getExternalFlags().isEmailVerified());
        final var expectedFeatures = UserExternalFlags.builder()
                .withFeature(Feature.EXTERNAL_DISPLAY_NAME)
                .withFeature(Feature.EXTERNAL_LAST_NAME)
                .withFeature(Feature.EXTERNAL_FIRST_NAME)
                .withFeature(Feature.EXTERNAL_EMAIL)
                .withFeature(Feature.EMAIL_VERIFIED)
                .getRawFeatures();
        assertEquals(expectedFeatures, UserExternalFlags.builder(user.getExternalFlags()).getRawFeatures());
        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        // The synchronization is one transaction, so the user it reads is read once.
        assertEquals(3, queryCount.getSelect());
        assertEquals(1, queryCount.getInsert());
        assertEquals(1, queryCount.getUpdate());
        assertEquals(5, queryCount.getTotal());
    }

    @Test
    void testReSyncUser() {
        userService.syncUserData("jdoe", "John", "Doe", "jdoe@test", "Doe John");
        userService.syncUserData("jdoe", "John2", "Doe3", null, null);
        var user = userService.getUser("jdoe");
        assertNotNull(user);
        assertEquals("jdoe", user.getUsername());
        assertEquals("John2", user.getFirstName());
        assertEquals("Doe3", user.getLastName());
        assertNull(user.getPassword());
        assertEquals("jdoe@test", user.getEmail());
        assertEquals("Doe3 John2", user.getDisplayName());
        assertTrue(user.getAuthorities().isEmpty());
        assertFalse(user.getExternalFlags().isEmailExternal());
        assertFalse(user.getExternalFlags().isDisplayNameExternal());
        assertTrue(user.getExternalFlags().isFirstNameExternal());
        assertTrue(user.getExternalFlags().isLastNameExternal());
        assertTrue(user.getExternalFlags().isEmailVerified());
        final var expectedFeatures = UserExternalFlags.builder()
                .withoutFeature(Feature.EXTERNAL_DISPLAY_NAME)
                .withFeature(Feature.EXTERNAL_LAST_NAME)
                .withFeature(Feature.EXTERNAL_FIRST_NAME)
                .withoutFeature(Feature.EXTERNAL_EMAIL)
                .withFeature(Feature.EMAIL_VERIFIED)
                .getRawFeatures();
        assertEquals(expectedFeatures, UserExternalFlags.builder(user.getExternalFlags()).getRawFeatures());
        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        // The synchronization is one transaction, so the user it reads is read once.
        assertEquals(5, queryCount.getSelect());
        assertEquals(1, queryCount.getInsert());
        assertEquals(1, queryCount.getUpdate());
        assertEquals(7, queryCount.getTotal());
    }

    @Test
    void testReSyncNullUser() {
        userService.syncUserData("jdoe", "John", "Doe", "jdoe@test", "Jon Doe");
        userService.syncUserData("jdoe", null, null, null, null);
        var user = userService.getUser("jdoe");
        assertNotNull(user);
        assertEquals("jdoe", user.getUsername());
        assertEquals("John", user.getFirstName());
        assertEquals("Doe", user.getLastName());
        assertNull(user.getPassword());
        assertEquals("jdoe@test", user.getEmail());
        assertEquals("Jon Doe", user.getDisplayName());
        assertFalse(user.getExternalFlags().isEmailExternal());
        assertFalse(user.getExternalFlags().isDisplayNameExternal());
        assertFalse(user.getExternalFlags().isFirstNameExternal());
        assertFalse(user.getExternalFlags().isLastNameExternal());
        assertTrue(user.getExternalFlags().isEmailVerified());
        final var expectedFeatures = UserExternalFlags.builder()
                .withoutFeature(Feature.EXTERNAL_DISPLAY_NAME)
                .withoutFeature(Feature.EXTERNAL_LAST_NAME)
                .withoutFeature(Feature.EXTERNAL_FIRST_NAME)
                .withoutFeature(Feature.EXTERNAL_EMAIL)
                .withFeature(Feature.EMAIL_VERIFIED)
                .getRawFeatures();
        assertEquals(expectedFeatures, UserExternalFlags.builder(user.getExternalFlags()).getRawFeatures());
        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        // The synchronization is one transaction, so the user it reads is read once.
        assertEquals(5, queryCount.getSelect());
        assertEquals(1, queryCount.getInsert());
        assertEquals(1, queryCount.getUpdate());
        assertEquals(7, queryCount.getTotal());
    }

    @Test
    void testEmpty() {
        assertFalse(userService.existsByName("Foo"));

        QueryCount queryCount = QueryCountHolder.getGrandTotal();
        assertEquals(1, queryCount.getSelect());
        assertEquals(1, queryCount.getTotal());
    }

    @Test
    void testSave() {
        Consumer<String> saveTask = username -> userService
                .addUser(username, "John", "Doe", "qwerty", "jdoe@test", "John Doe");

        String[] forbiddenNames = {"a..aa",
                ".aa",
                "aa.",
                " aa",
                "aa ",
                "a a",
                "a/",
                "a\\",
                "a:",
                "a*",
                "a?",
                "a\"",
                "a<",
                "a|",
                "a{",
                "a~",
                "a^",
                "a%",
                "a;",
                "a\u2028",
                "a\u2029",
                "a\t",
                "a\n",
                "a\r"};
        for (String username : forbiddenNames) {
            var e = assertThrows(ConstraintViolationException.class, () -> saveTask.accept(username),
                    "Must be not saved!");
            var constraint = e.getConstraintViolations().iterator().next();
            assertEquals("loginName", constraint.getPropertyPath().toString());
            assertFalse(userService.existsByName(username));
        }

        String[] allowedNames = {"a1!@#$&()_-+='.,", "фы漢語,汉语ęął", "a"};
        for (String username : allowedNames) {
            saveTask.accept(username);
            assertTrue(userService.existsByName(username));
        }
    }

}
