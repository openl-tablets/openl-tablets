package org.openl.rules.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.openl.rules.security.SimpleUser;
import org.openl.rules.webstudio.mail.MailSender;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.rules.webstudio.service.UserSettingManagementService;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.security.CurrentUserInfo;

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
}
