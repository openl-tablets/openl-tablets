package org.openl.rules.webstudio.web.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.DefaultLocale;

/**
 * @author Yury Molchan
 */
class UserModeTest {

    @Test
    @DefaultLocale("tr-TR")
    void readsTheModeWhateverTheLocaleOfTheMachine() {
        // The Turkish locale turns "i" into the dotted capital letter, which names no mode
        assertEquals(UserMode.SINGLE, UserMode.fromValue("single"));
        assertEquals(UserMode.MULTI, UserMode.fromValue("multi"));
    }
}
