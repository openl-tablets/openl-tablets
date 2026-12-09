package org.openl.studio.security.saml;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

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
}
