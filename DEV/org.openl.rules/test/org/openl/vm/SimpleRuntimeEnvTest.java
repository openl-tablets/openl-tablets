package org.openl.vm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import org.openl.rules.context.DefaultRulesRuntimeContext;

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

    @Test
    void makesTheDefaultContextOnceItIsAskedFor() {
        var env = new SimpleRuntimeEnv();
        var context = env.getContext();

        assertNotNull(context);
        assertSame(context, env.getContext());
        assertSame(context, env.copy().getContext());
        assertSame(context, env.cloneContextStack().peek());
    }

    @Test
    void keepsTheDefaultContextUnderAPushedOne() {
        var env = new SimpleRuntimeEnv();
        var pushed = new DefaultRulesRuntimeContext();
        env.pushContext(pushed);

        assertSame(pushed, env.getContext());
        assertSame(pushed, env.popContext());
        var byDefault = env.getContext();
        assertNotSame(pushed, byDefault);
        assertSame(byDefault, env.popContext());
    }

    @Test
    void replacesEveryContextByTheGivenOne() {
        var env = new SimpleRuntimeEnv();
        var given = new DefaultRulesRuntimeContext();
        env.pushContext(new DefaultRulesRuntimeContext());
        env.setContext(given);

        assertSame(given, env.getContext());
        assertEquals(1, env.cloneContextStack().size());

        env.setContext(null);
        assertNotSame(given, env.getContext());
        assertEquals(1, env.cloneContextStack().size());
    }
}
