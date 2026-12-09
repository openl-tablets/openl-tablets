package org.openl.vm;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class SimpleRuntimeEnvTest {

    @Test
    void givesBackANullTarget() {
        var env = new SimpleRuntimeEnv();
        env.pushThis(null);

        assertNull(env.getThis());
        assertNull(env.copy().getThis());
        assertNull(env.popThis());
    }

    @Test
    void givesBackTheTarget() {
        var env = new SimpleRuntimeEnv();
        var target = new Object();
        env.pushThis(target);

        assertSame(target, env.getThis());
        assertSame(target, env.copy().getThis());
        assertSame(target, env.popThis());
    }

    @Test
    void copiesAnEnvironmentWithoutATarget() {
        assertNull(new SimpleRuntimeEnv().copy().getThis());
    }
}
