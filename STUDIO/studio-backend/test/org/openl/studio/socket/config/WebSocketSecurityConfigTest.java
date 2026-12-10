package org.openl.studio.socket.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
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

/**
 * Pins what a client of the WebSocket channel may send and hear in the multi-user modes.
 *
 * @author Yury Molchan
 */
class WebSocketSecurityConfigTest {

    private static final Supplier<Authentication> USER = () -> UsernamePasswordAuthenticationToken
            .authenticated("jdoe", "", List.of());
    private static final Supplier<Authentication> VISITOR = () -> new AnonymousAuthenticationToken("key",
            "anonymousUser",
            AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

    private final AuthorizationManager<Message<?>> manager = new WebSocketSecurityConfig()
            .messageAuthorizationManager();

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

    private boolean granted(Supplier<Authentication> who, SimpMessageType type, @Nullable String destination) {
        var headers = SimpMessageHeaderAccessor.create(type);
        if (destination != null) {
            headers.setDestination(destination);
        }
        var message = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
        return manager.authorize(who, message).isGranted();
    }
}
