package org.openl.rules.webstudio.mail;

import static org.openl.rules.rest.MailController.MAIL_VERIFY_TOKEN;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Properties;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.URLName;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.web.util.HtmlUtils;

import org.openl.rules.security.User;
import org.openl.rules.webstudio.mail.config.MailSenderProperties;
import org.openl.rules.webstudio.service.UserSettingManagementService;
import org.openl.rules.webstudio.web.servlet.StudioDispatcherServlet;
import org.openl.util.IOUtils;


/**
 * The implementation of SMTP client, that allows to send mails to SMTP Server.
 */
@RequiredArgsConstructor
@Slf4j
public class MailSender {

    /**
     * Long enough that the token cannot be found by trying: 62 symbols in each of the 16 places. A setting of a user
     * holds no longer value.
     */
    private static final int TOKEN_LENGTH = 16;
    private static final String MAIL_VERIFICATION_TEMPLATE = "/templates/email-verification.eml";

    private final MailSenderProperties settings;
    private final UserSettingManagementService userSettingManagementService;

    /**
     * Sends an e-mail for verification to the given user.
     *
     * <p>A missing first name leaves the greeting without a name. The name is shown as it is written: a character that
     * means something in HTML, such as {@code <} or {@code &}, is escaped.
     *
     * @return true if the e-mail was sent, or false if it could not be sent
     */
    public boolean sendVerificationMail(User user, HttpServletRequest httpServletRequest) {
        var token = RandomStringUtils.secure().nextAlphanumeric(TOKEN_LENGTH);
        var emailWasSent = false;

        var verificationLink = createVerificationLink(httpServletRequest.getRequestURL().toString(), token);

        try {
            if (isValidEmailSettings()) {

                // Read template
                String template;
                try (var templateStream = getClass().getResourceAsStream(MAIL_VERIFICATION_TEMPLATE)) {
                    template = new String(templateStream.readAllBytes(), StandardCharsets.UTF_8);
                }

                // substitute values
                var emailContent = template
                        .replace("${link}", verificationLink)
                        .replace("${from}", settings.getUser())
                        // The greeting is a part of the HTML body, so the name is shown as it is written.
                        .replace("${user}", HtmlUtils.htmlEscape(Objects.requireNonNullElse(user.getFirstName(), "")))
                        .replace("${email}", user.getEmail());

                // Parse eml template
                var msg = new MimeMessage(null, IOUtils.toInputStream(emailContent));
                msg.saveChanges();

                // Send email
                try (var transport = getTransport(settings.getUrl(), settings.getUser(), settings.getPassword())) {
                    transport.sendMessage(msg, msg.getAllRecipients());
                    userSettingManagementService.setProperty(user.getUsername(), MAIL_VERIFY_TOKEN, token);
                    emailWasSent = true;
                }
            }

        } catch (MessagingException | IOException e) {
            log.error("Mail message preparation failed: ", e);
        }
        return emailWasSent;
    }

    public Transport getTransport(String url, String user, String password) throws MessagingException {
        var props = new Properties();
        props.setProperty("mail.smtp.starttls.enable", "true");
        props.setProperty("mail.smtps.starttls.enable", "true");
        Session session = Session.getInstance(props);
        var transport = session.getTransport(new URLName(url));
        transport.connect(user, password);
        return transport;
    }

    /**
     * Builds the address the recipient follows to confirm their e-mail.
     *
     * <p>The application is rooted where the API prefix begins, so the link is the request address with that
     * prefix and everything after it dropped. A deployment context path is kept: only the last occurrence of
     * the prefix is cut, so a context path that itself ends in {@code /rest} survives.
     *
     * <p>The prefix is a whole path segment. A user name that starts with {@code rest}, the last segment of some
     * request addresses, is not taken for it.
     *
     * @param requestUrl the full address the request arrived at
     * @param token      the verification token to carry
     * @return the verification address
     */
    static String createVerificationLink(String requestUrl, String token) {
        var prefixAt = requestUrl.lastIndexOf(StudioDispatcherServlet.REST_PATH + "/");
        var root = prefixAt < 0 ? requestUrl : requestUrl.substring(0, prefixAt);
        return root + "/email?token=" + token;
    }

    public boolean isValidEmailSettings() {
        return settings.isValidEmailSettings();
    }
}
