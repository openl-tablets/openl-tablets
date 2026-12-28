package org.openl.rules.rest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import jakarta.servlet.http.HttpServletRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.openl.rules.webstudio.mail.MailSender;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.rules.webstudio.service.UserSettingManagementService;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.security.CurrentUserInfo;
import org.openl.studio.security.IncompleteProfileAllowed;
import org.openl.studio.security.OwnerOrAdminPrivilege;
import org.openl.studio.security.ProfileCompleteness;
import org.openl.util.StringUtils;

@RestController
@RequiredArgsConstructor
@RequestMapping("/mail")
@Tag(name = "Mail")
public class MailController {

    public static final String MAIL_VERIFY_TOKEN = "mail.verify.token";

    private final MailSender mailSender;
    private final UserSettingManagementService userSettingManagementService;
    private final UserManagementService userManagementService;
    private final CurrentUserInfo currentUserInfo;
    private final ProfileCompleteness profileCompleteness;

    @Operation(summary = "mail.verify.summary", description = "mail.verify.desc")
    @GetMapping("/verify/{token}")
    @IncompleteProfileAllowed
    public void verify(@Parameter(description = "mail.verify.param.token") @PathVariable("token") String token) {
        var username = currentUserInfo.getUserName();
        var user = userManagementService.getUser(username);
        var dbToken = userSettingManagementService.getStringProperty(username, MAIL_VERIFY_TOKEN);
        if (user != null && matches(dbToken, token)) {
            userManagementService.updateUserData(user.getUsername(),
                    user.getFirstName(),
                    user.getLastName(),
                    null,
                    user.getEmail(),
                    user.getDisplayName(),
                    true);
            userSettingManagementService.setProperty(username, MAIL_VERIFY_TOKEN, "");
        } else {
            throw new BadRequestException("mail.wrong.token");
        }
    }

    /**
     * Whether the given token is the one sent to the user. No token is waiting once the address is verified, so
     * nothing matches then. The time the comparison takes tells nothing about the token.
     */
    private static boolean matches(@Nullable String sent, String given) {
        return StringUtils.isNotBlank(sent) && MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8),
                given.getBytes(StandardCharsets.UTF_8));
    }

    @Operation(summary = "mail.send-verification.summary", description = "mail.send-verification.desc")
    @PostMapping("/send/{username}")
    @IncompleteProfileAllowed
    @OwnerOrAdminPrivilege
    public void sendVerification(HttpServletRequest request,
                                 @Parameter(description = "mail.send-verification.param.username") @PathVariable("username") String username) {
        var currentUsername = currentUserInfo.getUserName();
        if (!username.equals(currentUsername)) {
            // Only the verification of the own email stays available with an incomplete profile
            profileCompleteness.requireComplete(currentUsername);
        }
        var user = userManagementService.getUser(username);
        if (user == null) {
            throw new NotFoundException("users.message", username);
        }
        if (StringUtils.isBlank(user.getEmail())) {
            throw new BadRequestException("mail.no.email");
        }
        var emailWasSent = mailSender.sendVerificationMail(user, request);
        if (!emailWasSent) {
            throw new ForbiddenException("default.message");
        }
    }
}
