package org.openl.studio.socket.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

import org.openl.studio.security.ProfileCompleteness;

/**
 * Pins what a client of the WebSocket channel may send and hear.
 *
 * @author Yury Molchan
 */
class WebSocketSecurityConfigTest {

    private static final Supplier<Authentication> USER = () -> UsernamePasswordAuthenticationToken
            .authenticated("jdoe", "", List.of());
    private static final Supplier<Authentication> VISITOR = () -> new AnonymousAuthenticationToken("key",
            "anonymousUser",
            AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

    private final ProfileCompleteness profiles = mock(ProfileCompleteness.class);
    private final WebSocketSecurityConfig config = new WebSocketSecurityConfig(profiles);
    private final AuthorizationManager<Message<?>> manager = config.messageAuthorizationManager();

    @BeforeEach
    void setUp() {
        when(profiles.isComplete("jdoe")).thenReturn(true);
    }

    @Test
    void aSignedInUserCannotSpeakOnTheBroker() {
        assertFalse(granted(USER, SimpMessageType.MESSAGE, "/topic/public/notification.txt"),
                "a user must not broadcast the notification of an administrator");
        assertFalse(granted(USER, SimpMessageType.MESSAGE, "/topic/projects/changed-user1a2b3c"));
        assertFalse(granted(USER, SimpMessageType.MESSAGE, "/queue/errors-user1a2b3c"));
    }

    @Test
    void aSignedInUserHearsTheTopicsOfItsOwnSessions() {
        assertTrue(granted(USER, SimpMessageType.SUBSCRIBE, "/user/topic/projects/changed"));
        assertFalse(granted(USER, SimpMessageType.SUBSCRIBE, "/topic/projects/changed-user1a2b3c"),
                "a user must not hear the session of another user");
        assertFalse(granted(USER, SimpMessageType.SUBSCRIBE, "/queue/errors-user1a2b3c"));
    }

    @Test
    void anyoneHearsThePublicTopics() {
        assertTrue(granted(VISITOR, SimpMessageType.SUBSCRIBE, "/topic/public/notification.txt"));
        assertTrue(granted(VISITOR, SimpMessageType.SUBSCRIBE, "/app/public/notification.txt"));
        assertTrue(granted(VISITOR, SimpMessageType.SUBSCRIBE, "/user/queue/errors"));
        assertTrue(granted(VISITOR, SimpMessageType.CONNECT, null));
    }

    @Test
    void onlyASignedInUserSendsToTheApplication() {
        assertTrue(granted(USER, SimpMessageType.MESSAGE, "/app/admin/notification.txt"));
        assertFalse(granted(VISITOR, SimpMessageType.MESSAGE, "/app/admin/notification.txt"));
        assertFalse(granted(VISITOR, SimpMessageType.SUBSCRIBE, "/user/topic/projects/changed"));
    }

    @Test
    void aUserWithoutACompleteProfileHearsThePublicTopicsOnly() {
        when(profiles.isComplete("jdoe")).thenReturn(false);

        for (var rules : List.of(manager, config.noMessageAuthorizationManager())) {
            assertTrue(granted(rules, USER, SimpMessageType.CONNECT, null));
            assertTrue(granted(rules, USER, SimpMessageType.SUBSCRIBE, "/topic/public/notification.txt"));
            assertFalse(granted(rules, USER, SimpMessageType.SUBSCRIBE, "/user/topic/projects/changed"));
            assertFalse(granted(rules, USER, SimpMessageType.MESSAGE, "/app/admin/notification.txt"));
        }
    }

    @Test
    void theSingleUserSendsAndHearsEverything() {
        var rules = config.noMessageAuthorizationManager();

        assertTrue(granted(rules, USER, SimpMessageType.SUBSCRIBE, "/user/topic/projects/changed"));
        assertTrue(granted(rules, USER, SimpMessageType.MESSAGE, "/app/admin/notification.txt"));
    }

    private boolean granted(Supplier<Authentication> who, SimpMessageType type, @Nullable String destination) {
        return granted(manager, who, type, destination);
    }

    private static boolean granted(AuthorizationManager<Message<?>> rules,
                                   Supplier<Authentication> who,
                                   SimpMessageType type,
                                   @Nullable String destination) {
        var headers = SimpMessageHeaderAccessor.create(type);
        if (destination != null) {
            headers.setDestination(destination);
        }
        var message = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
        return rules.authorize(who, message).isGranted();
    }
}
