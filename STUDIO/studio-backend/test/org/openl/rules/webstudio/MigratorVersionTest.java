package org.openl.rules.webstudio;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests which versions of the settings a migration takes.
 *
 * @author Yury Molchan
 */
class MigratorVersionTest {

    @Test
    void comparesTheNumbersOfAVersion() {
        assertTrue(Migrator.isBefore("5.23.1", "5.24.0"));
        assertTrue(Migrator.isBefore("7.2.0", "7.10.0"), "compared as text, 7.2.0 follows 7.10.0");
        assertFalse(Migrator.isBefore("7.10.0", "7.2.0"));
        assertFalse(Migrator.isBefore("10.0.0", "7.1.0"), "compared as text, 10.0.0 precedes 7.1.0");
        assertTrue(Migrator.isBefore("5.9.0", "5.24.0"));
        assertFalse(Migrator.isBefore("7.1.0", "7.1.0"));
    }

    @Test
    void leavesOutWhatFollowsTheNumbers() {
        assertFalse(Migrator.isBefore("7.2.0-SNAPSHOT", "7.2.0"), "a snapshot is migrated as its release");
        assertTrue(Migrator.isBefore("7.2.0-SNAPSHOT", "7.10.0"));
        assertFalse(Migrator.isBefore("7.10.0-SNAPSHOT", "7.2.0"));
    }

    @Test
    void takesAVersionThatIsNoNumberAsTheNewest() {
        assertFalse(Migrator.isBefore("???", "7.1.0"));
        assertFalse(Migrator.isBefore("${project.version}", "7.1.0"));
    }
}
