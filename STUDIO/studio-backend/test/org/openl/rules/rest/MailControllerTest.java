package org.openl.rules.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.openl.rules.security.SimpleUser;
import org.openl.rules.webstudio.mail.MailSender;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.rules.webstudio.service.UserSettingManagementService;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.security.CurrentUserInfo;
import org.openl.studio.security.ProfileCompleteness;

/**
 * Unit tests for {@link MailController}.
 *
 * @author Yury Molchan
 */
@ExtendWith(MockitoExtension.class)
class MailControllerTest {

    @Mock
    private MailSender mailSender;
    @Mock
    private UserSettingManagementService userSettingManagementService;
    @Mock
    private UserManagementService userManagementService;
    @Mock
    private CurrentUserInfo currentUserInfo;
    @Mock
    private ProfileCompleteness profileCompleteness;
    @Mock
    private HttpServletRequest request;
    @InjectMocks
    private MailController controller;

    @Test
    void sendVerification_unknownUser_isNotFound() {
        var error = assertThrows(NotFoundException.class, () -> controller.sendVerification(request, "ghost"));

        assertEquals("openl.error.404.users.message", error.getErrorCode());
        verifyNoInteractions(mailSender);
    }

    @Test
    void sendVerification_userWithoutEmail_isBadRequest() {
        var user = SimpleUser.builder().setUsername("jdoe").build();
        when(userManagementService.getUser("jdoe")).thenReturn(user);

        var error = assertThrows(BadRequestException.class, () -> controller.sendVerification(request, "jdoe"));

        assertEquals("openl.error.400.mail.no.email", error.getErrorCode());
        verifyNoInteractions(mailSender);
    }

    @Test
    void sendVerification_toAnotherUser_needsACompleteProfileOfTheSender() {
        when(currentUserInfo.getUserName()).thenReturn("admin");
        doThrow(new ConflictException("profile.incomplete.message", "no email")).when(profileCompleteness)
                .requireComplete("admin");

        assertThrows(ConflictException.class, () -> controller.sendVerification(request, "jdoe"));

        verifyNoInteractions(mailSender);
    }

    @Test
    void sendVerification_toTheUserItself_needsNoCompleteProfile() {
        var user = SimpleUser.builder().setUsername("jdoe").setEmail("jdoe@example.com").build();
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        when(userManagementService.getUser("jdoe")).thenReturn(user);
        when(mailSender.sendVerificationMail(user, request)).thenReturn(true);

        controller.sendVerification(request, "jdoe");

        verify(mailSender).sendVerificationMail(user, request);
        verifyNoInteractions(profileCompleteness);
    }

    @Test
    void verify_tokenSentToTheUser_marksTheAddressVerified() {
        var user = SimpleUser.builder().setUsername("jdoe").setEmail("jdoe@example.com").build();
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        when(userManagementService.getUser("jdoe")).thenReturn(user);
        when(userSettingManagementService.getStringProperty("jdoe", MailController.MAIL_VERIFY_TOKEN))
                .thenReturn("s3cretT0ken");

        controller.verify("s3cretT0ken");

        verify(userManagementService).updateUserData("jdoe", null, null, null, "jdoe@example.com", null, true);
        verify(userSettingManagementService).setProperty("jdoe", MailController.MAIL_VERIFY_TOKEN, "");
    }

    @Test
    void verify_anotherToken_isBadRequest() {
        var user = SimpleUser.builder().setUsername("jdoe").build();
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        when(userManagementService.getUser("jdoe")).thenReturn(user);
        when(userSettingManagementService.getStringProperty("jdoe", MailController.MAIL_VERIFY_TOKEN))
                .thenReturn("s3cretT0ken");

        var error = assertThrows(BadRequestException.class, () -> controller.verify("s3cretT0kem"));

        assertEquals("openl.error.400.mail.wrong.token", error.getErrorCode());
        verify(userManagementService, never()).updateUserData(any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void verify_noTokenWaiting_matchesNothing(String waiting) {
        var user = SimpleUser.builder().setUsername("jdoe").build();
        when(currentUserInfo.getUserName()).thenReturn("jdoe");
        when(userManagementService.getUser("jdoe")).thenReturn(user);
        when(userSettingManagementService.getStringProperty("jdoe", MailController.MAIL_VERIFY_TOKEN))
                .thenReturn(waiting);

        assertThrows(BadRequestException.class, () -> controller.verify(" "));

        verify(userManagementService, never()).updateUserData(any(), any(), any(), any(), any(), any(), anyBoolean());
    }
}
