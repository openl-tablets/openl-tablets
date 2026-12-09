package org.openl.rules.webstudio.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.security.standalone.dao.UserSettingDao;
import org.openl.rules.webstudio.service.config.UserManagementConfiguration;

/**
 * A setting of a user is stored, changed, read and removed by its user and its key.
 */
@SpringJUnitConfig(classes = {DBTestConfiguration.class,
        UserManagementConfiguration.class,
        AclServiceTestConfiguration.class})
@TestPropertySource(properties = {"db.url = jdbc:h2:mem:temp;DB_CLOSE_DELAY=-1",
        "db.user =",
        "db.password =",
        "db.maximumPoolSize = 3"})
class UserSettingDaoTest {

    @Autowired
    private UserSettingDao userSettingDao;

    @Autowired
    private UserManagementService userService;

    @Autowired
    @Qualifier("flywayDBReset")
    private Flyway flywayDBReset;

    @BeforeEach
    void setUp() {
        flywayDBReset.clean();
        flywayDBReset.migrate();
        userService.addUser("jdoe", "John", "Doe", "qwerty", "jdoe@test", "John Doe");
        userService.addUser("jroe", "Jane", "Roe", "qwerty", "jroe@test", "Jane Roe");
    }

    @Test
    void storesChangesAndRemovesASettingOfOneUser() {
        assertNull(userSettingDao.getProperty("jdoe", "token"));

        userSettingDao.setProperty("jdoe", "token", "first");
        userSettingDao.setProperty("jroe", "token", "other");
        assertEquals("first", userSettingDao.getProperty("jdoe", "token").getSettingValue());

        userSettingDao.setProperty("jdoe", "token", "second");
        assertEquals("second", userSettingDao.getProperty("jdoe", "token").getSettingValue());
        assertNull(userSettingDao.getProperty("jdoe", "other"));

        userSettingDao.removeProperty("jdoe", "token");
        assertNull(userSettingDao.getProperty("jdoe", "token"));
        assertEquals("other", userSettingDao.getProperty("jroe", "token").getSettingValue());
    }
}
