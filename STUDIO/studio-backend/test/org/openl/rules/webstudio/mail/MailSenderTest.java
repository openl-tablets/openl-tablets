package org.openl.rules.webstudio.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.Message;
import jakarta.mail.Transport;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.openl.rules.security.User;
import org.openl.rules.webstudio.mail.config.MailSenderProperties;
import org.openl.rules.webstudio.service.UserSettingManagementService;

/**
 * Pins the address a verification e-mail points the recipient at, and the text it greets the recipient with.
 *
 * @author Yury Molchan
 */
class MailSenderTest {

    private static final String TOKEN = "12345678";

    @Test
    void linkDropsTheApiPrefixOfARootDeployment() {
        assertEquals("http://openl.example.com/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com/rest/mail/send/admin", TOKEN));
    }

    @Test
    void linkKeepsAContextPathThatContainsTheWordWeb() {
        // "/webstudio" used to be cut here, because it contains the former "/web" prefix (EPBDS-16690).
        assertEquals("http://openl.example.com:8080/webstudio/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com:8080/webstudio/rest/mail/send/admin",
                        TOKEN));
    }

    @Test
    void linkKeepsAContextPathThatEndsWithTheApiPrefix() {
        assertEquals("http://openl.example.com/rest/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com/rest/rest/mail/send/admin", TOKEN));
    }

    @Test
    void linkIgnoresAUserNameThatStartsWithTheApiPrefix() {
        // The user name is the last segment of the address, and "/restore" starts with "/rest".
        assertEquals("http://openl.example.com:8080/webstudio/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com:8080/webstudio/rest/mail/send/restore",
                        TOKEN));
        assertEquals("http://openl.example.com/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com/rest/users/rest", TOKEN));
        assertEquals("http://openl.example.com/rest/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com/rest/rest/mail/send/rest", TOKEN));
    }

    @Test
    void addressWithoutTheApiPrefixIsTakenAsTheRoot() {
        assertEquals("http://openl.example.com/email?token=" + TOKEN,
                MailSender.createVerificationLink("http://openl.example.com", TOKEN));
    }

    @Test
    void greetingShowsTheFirstNameAsItIsWritten() throws Exception {
        var sender = spy(new MailSender(new MailSenderProperties("smtp://mail.example.com", "openl@example.com",
                "secret"), mock(UserSettingManagementService.class)));
        var transport = mock(Transport.class);
        doReturn(transport).when(sender).getTransport(anyString(), anyString(), anyString());
        var user = mock(User.class);
        when(user.getUsername()).thenReturn("tom");
        when(user.getFirstName()).thenReturn("Tom <Jr> & Co");
        when(user.getEmail()).thenReturn("tom@example.com");
        var request = mock(HttpServletRequest.class);
        when(request.getRequestURL()).thenReturn(new StringBuffer("http://openl.example.com/rest/mail/send/tom"));

        assertTrue(sender.sendVerificationMail(user, request));

        var message = ArgumentCaptor.forClass(Message.class);
        verify(transport).sendMessage(message.capture(), any());
        var content = message.getValue().getContent().toString();
        assertTrue(content.contains("Hello Tom &lt;Jr&gt; &amp; Co,"), content);
    }
}
