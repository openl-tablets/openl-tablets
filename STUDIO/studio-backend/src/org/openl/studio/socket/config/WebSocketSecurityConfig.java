package org.openl.studio.socket.config;

import static org.springframework.security.authorization.AuthenticatedAuthorizationManager.authenticated;
import static org.springframework.security.authorization.AuthorizationManagers.allOf;

import java.util.function.Supplier;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.messaging.access.intercept.MessageAuthorizationContext;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;

import org.openl.studio.security.ProfileCompleteness;

/**
 * What a client of the WebSocket channel may send and hear.
 *
 * <p>As in the REST API, a user whose profile has no email or no display name hears the public destinations only.
 */
@Configuration
@RequiredArgsConstructor
public class WebSocketSecurityConfig {

    private static final String[] PUBLIC_DESTINATIONS = {
            "/topic/public/**",
            "/app/public/**",
            "/user/queue/errors"
    };

    private final ProfileCompleteness profileCompleteness;

    @Bean
    @ConditionalOnExpression("'${user.mode}' != 'single'")
    public AuthorizationManager<Message<?>> messageAuthorizationManager() {
        return MessageMatcherDelegatingAuthorizationManager.builder()
                // Allow unauthenticated users to connect to the WebSocket server
                .nullDestMatcher().permitAll()
                // Grant access to the specific destinations
                .simpSubscribeDestMatchers(PUBLIC_DESTINATIONS).permitAll()
                // Only the server speaks on the broker. A message a client sent there would reach every subscriber
                // as if the server had said it, and a subscription there past the user prefix would hear the queues
                // of the sessions of other users.
                .simpDestMatchers("/topic/**", "/queue/**").denyAll()
                // Any other message needs authentication and a complete profile.
                .anyMessage().access(allOf(authenticated(), this::hasCompleteProfile))
                .build();
    }

    @Bean
    @ConditionalOnExpression("'${user.mode}' == 'single'")
    public AuthorizationManager<Message<?>> noMessageAuthorizationManager() {
        return MessageMatcherDelegatingAuthorizationManager.builder()
                .nullDestMatcher().permitAll()
                .simpSubscribeDestMatchers(PUBLIC_DESTINATIONS).permitAll()
                .anyMessage().access(this::hasCompleteProfile)
                .build();
    }

    private AuthorizationDecision hasCompleteProfile(Supplier<Authentication> authentication,
                                                     MessageAuthorizationContext<?> context) {
        return new AuthorizationDecision(profileCompleteness.isComplete(authentication.get().getName()));
    }

}
