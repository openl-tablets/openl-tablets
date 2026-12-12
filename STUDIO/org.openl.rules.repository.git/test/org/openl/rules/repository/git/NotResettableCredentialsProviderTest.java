package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URISyntaxException;

import org.eclipse.jgit.transport.CredentialItem;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.Test;

class NotResettableCredentialsProviderTest {

    private static final String BLOCKED = "Problem communicating with 'Design' Git server, please contact admin.";

    private final URIish uri = uri();

    @Test
    void refusesWrongCredentialsWhileTheRepositoryIsInitialized() {
        var provider = provider(60, null);

        var e = assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));

        assertEquals("Incorrect login or password for 'Design' Git repository.", e.getMessage());
    }

    @Test
    void delaysTheNextAttemptAfterAFailedOne() {
        var provider = initialized(300, null);
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);

        var e = assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));
        assertTrue(e.getMessage().matches(
                "Problem communicating with 'Design' Git server, will retry automatically in (4|5) minute\\(s\\)\\."),
                e.getMessage());

        e = assertThrows(InvalidCredentialsException.class,
                () -> provider.validateAuthorizationState(GitActionType.PUSH));
        assertTrue(e.getMessage().startsWith("Problem communicating with 'Design' Git server, will retry"),
                e.getMessage());
    }

    @Test
    void tellsTheDelayInSecondsWhenItIsShorterThanAMinute() {
        var provider = initialized(30, null);
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);

        var e = assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));

        assertTrue(e.getMessage().matches(".* will retry automatically in (29|30) second\\(s\\)\\."), e.getMessage());
    }

    @Test
    void tellsADelayLongerThanAnIntOfMilliseconds() {
        var provider = initialized(30 * 24 * 60 * 60, null);
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);

        var e = assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));

        assertTrue(e.getMessage().matches(".* will retry automatically in (43199|43200) minute\\(s\\)\\."),
                e.getMessage());
    }

    @Test
    void allowsTheNextAttemptOnceTheDelayHasPassed() {
        var provider = initialized(0, null);
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);
        assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));

        passTheDelay();

        assertDoesNotThrow(() -> provider.validateAuthorizationState(GitActionType.FETCH_ALL));
    }

    @Test
    void blocksTheRepositoryAfterTooManyFailedAttempts() {
        var provider = initialized(0, 2);
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);
        assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));
        passTheDelay();
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);

        var e = assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));
        assertEquals(BLOCKED, e.getMessage());

        passTheDelay();
        e = assertThrows(InvalidCredentialsException.class,
                () -> provider.validateAuthorizationState(GitActionType.FETCH_ALL));
        assertEquals(BLOCKED, e.getMessage());
    }

    @Test
    void forgetsTheFailuresOnceEveryFailedActionSucceeds() {
        var provider = initialized(300, 2);
        provider.validateAuthorizationState(GitActionType.FETCH_ALL);
        provider.validateAuthorizationState(GitActionType.PUSH);
        assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));

        provider.successAuthentication(GitActionType.FETCH_ALL);
        assertThrows(InvalidCredentialsException.class,
                () -> provider.validateAuthorizationState(GitActionType.FETCH_ALL),
                "a failed push still delays the attempts");

        provider.successAuthentication(GitActionType.PUSH);
        assertDoesNotThrow(() -> provider.validateAuthorizationState(GitActionType.FETCH_ALL));

        var e = assertThrows(InvalidCredentialsException.class, () -> provider.reset(uri));
        assertTrue(e.getMessage().contains("will retry automatically"), "the count of failures starts again");
    }

    @Test
    void keepsTheCredentialsWhenAskedToClearThem() {
        var provider = provider(60, null);

        provider.clear();

        var username = new CredentialItem.Username();
        var password = new CredentialItem.Password();
        assertTrue(provider.get(uri, username, password));
        assertEquals("user", username.getValue());
        assertArrayEquals("secret".toCharArray(), password.getValue());
    }

    /**
     * Waits until the clock is past the millisecond of the last failure, so a delay of no seconds has passed.
     */
    private static void passTheDelay() {
        var failedAt = System.currentTimeMillis();
        while (System.currentTimeMillis() <= failedAt) {
            Thread.onSpinWait();
        }
    }

    private static NotResettableCredentialsProvider provider(int seconds, Integer maxAttempts) {
        return new NotResettableCredentialsProvider("user", "secret", "Design", seconds, maxAttempts);
    }

    private static NotResettableCredentialsProvider initialized(int seconds, Integer maxAttempts) {
        var provider = provider(seconds, maxAttempts);
        provider.successAuthentication(GitActionType.INIT);
        return provider;
    }

    private static URIish uri() {
        try {
            return new URIish("https://git.example.com/rules.git");
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
