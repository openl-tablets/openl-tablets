package org.openl.studio.security.saml;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * The SAML registrations while the sign-in cannot be set up.
 *
 * @author Yury Molchan
 */
class LazyInMemoryRelyingPartyRegistrationRepositoryTest {

    @Test
    void holdsNoRegistrationWhileTheSignInCannotBeSetUp() {
        var repository = new LazyInMemoryRelyingPartyRegistrationRepository(new MockEnvironment());

        assertNull(repository.findByRegistrationId("webstudio"));
        assertFalse(repository.iterator().hasNext());
    }

    /** The requests that come while one sets the sign-in up wait for it, and do not read the metadata themselves. */
    @Test
    void setsTheSignInUpOnceForTheRequestsThatComeMeanwhile() throws Exception {
        var attempts = new AtomicInteger();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var settings = new MockEnvironment() {
            @Override
            public String getProperty(String key) {
                // The key of the service provider is the first setting an attempt reads
                if ("security.saml.local-key".equals(key) && attempts.incrementAndGet() > 1) {
                    started.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.getProperty(key);
            }
        };
        var repository = new LazyInMemoryRelyingPartyRegistrationRepository(settings);
        assertEquals(1, attempts.get(), "the start tries once");

        var first = Thread.ofPlatform().daemon().start(() -> repository.findByRegistrationId("webstudio"));
        assertTrue(started.await(30, TimeUnit.SECONDS));
        var second = Thread.ofPlatform().daemon().start(repository::iterator);
        await("the second request waits").atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(10))
                .until(() -> second.getState() == Thread.State.WAITING);
        release.countDown();
        first.join(30_000);
        second.join(30_000);

        assertEquals(2, attempts.get(), "the second request took what the first one got");
        assertNull(repository.findByRegistrationId("webstudio"));
        assertEquals(3, attempts.get(), "a later request tries again");
    }
}
