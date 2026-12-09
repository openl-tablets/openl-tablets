package org.openl.types;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class StaticOpenClassTest {

    @Test
    void aTypeThatIsNotThereIsNotFound() {
        assertNull(NullOpenClass.the.toStaticClass().findType("Missing"));
    }
}
