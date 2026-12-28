package org.openl.studio.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Keeps a user whose profile has no email or no display name from working through the REST API, as the screens do.
 *
 * <p>It refuses every request of such a user, also a read, whatever the permissions of the user are: see
 * {@link ProfileCompleteness#requireComplete}. Only an endpoint with {@link IncompleteProfileAllowed} stays available,
 * so a new endpoint is not available by default.
 *
 * <p>It reads the profile for every request. The user thus continues without a new sign-in after the profile is
 * complete. A request before the sign-in has no user, and the interceptor lets it through.
 */
@Component
@RequiredArgsConstructor
public class CompleteProfileInterceptor implements HandlerInterceptor {

    private final CurrentUserInfo currentUserInfo;
    private final ProfileCompleteness profileCompleteness;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var username = currentUserInfo.getUserName();
        if (username != null && !allowsIncompleteProfile(handler)) {
            profileCompleteness.requireComplete(username);
        }
        return true;
    }

    private static boolean allowsIncompleteProfile(Object handler) {
        return handler instanceof HandlerMethod method
                && (method.hasMethodAnnotation(IncompleteProfileAllowed.class)
                || method.getBeanType().isAnnotationPresent(IncompleteProfileAllowed.class));
    }
}
