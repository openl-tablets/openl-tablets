package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;

import org.openl.rules.rest.MailController;
import org.openl.rules.rest.UsersController;
import org.openl.studio.common.SysInfoController;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.telemetry.rest.controller.TelemetryController;

class CompleteProfileInterceptorTest {

    private final CurrentUserInfo currentUser = mock(CurrentUserInfo.class);
    private final ProfileCompleteness completeness = mock(ProfileCompleteness.class);
    private final CompleteProfileInterceptor interceptor = new CompleteProfileInterceptor(currentUser, completeness);

    @BeforeEach
    void anIncompleteProfile() {
        when(currentUser.getUserName()).thenReturn("jdoe");
        doThrow(new ConflictException("profile.incomplete.message", "no email")).when(completeness)
                .requireComplete("jdoe");
    }

    private boolean preHandle(Object handler) {
        return interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), handler);
    }

    private static Stream<HandlerMethod> endpointsOf(Class<?> controller) {
        return Arrays.stream(controller.getDeclaredMethods())
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                .map(method -> new HandlerMethod(mock(controller), method));
    }

    private static HandlerMethod endpoint(Class<?> controller, String name) {
        return endpointsOf(controller).filter(method -> method.getMethod().getName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private Set<String> availableOf(Class<?> controller) {
        return endpointsOf(controller).filter(this::isAvailable)
                .map(method -> method.getMethod().getName())
                .collect(Collectors.toSet());
    }

    private boolean isAvailable(HandlerMethod endpoint) {
        try {
            return preHandle(endpoint);
        } catch (ConflictException e) {
            return false;
        }
    }

    /** The user reads and changes the own profile, and none of the other users. */
    @Test
    void leavesTheOwnProfileAvailable() {
        assertEquals(Set.of("getUserProfile", "editUserProfile", "editUserInfo"), availableOf(UsersController.class));
    }

    @Test
    void leavesTheVerificationOfTheEmailAvailable() {
        assertEquals(Set.of("verify", "sendVerification"), availableOf(MailController.class));
    }

    @Test
    void leavesTheGeneralInformationAvailable() {
        assertEquals(Set.of("getSysInfo", "getOpenLInfo", "getBuildInfo", "getHttpInfo"),
                availableOf(SysInfoController.class));
        assertEquals(Set.of("telemetry", "relay"), availableOf(TelemetryController.class));
    }

    @Test
    void refusesWhateverIsNotMarked() {
        var getUsers = endpoint(UsersController.class, "getAllUsers");
        assertThrows(ConflictException.class, () -> preHandle(getUsers));

        var notAController = new Object();
        assertThrows(ConflictException.class, () -> preHandle(notAController));
    }

    @Test
    void letsAUserWithACompleteProfileThrough() {
        when(currentUser.getUserName()).thenReturn("asmith");

        assertTrue(preHandle(endpoint(UsersController.class, "getAllUsers")));
    }

    /** A request before the sign-in has no user, so there is no profile to read. */
    @Test
    void letsARequestOfNoUserThrough() {
        when(currentUser.getUserName()).thenReturn(null);

        assertTrue(preHandle(new Object()));
        verifyNoInteractions(completeness);
    }
}
