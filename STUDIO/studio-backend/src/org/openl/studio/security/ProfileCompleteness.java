package org.openl.studio.security;

import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import org.openl.rules.security.User;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.studio.common.exception.ConflictException;
import org.openl.util.StringUtils;

/**
 * Tells whether OpenL Studio knows who a user is: the profile of the user has an email and a display name.
 *
 * <p>A user who is not stored has neither.
 */
@Service
@RequiredArgsConstructor
public class ProfileCompleteness {

    private final UserManagementService userManagementService;

    public boolean isComplete(String username) {
        return emptyFields(userManagementService.getUserDetails(username)).isEmpty();
    }

    /**
     * Refuses a user whose profile has no email or no display name.
     *
     * <p>The refusal names the empty fields. When an external system controls one of them, the user cannot enter it.
     * The refusal then has a code of its own and sends the user to the administrator.
     *
     * @throws ConflictException when the profile is not complete
     */
    public void requireComplete(String username) {
        var user = userManagementService.getUserDetails(username);
        var emptyFields = emptyFields(user);
        if (!emptyFields.isEmpty()) {
            throw new ConflictException(
                    isControlledExternally(user) ? "profile.incomplete.external.message" : "profile.incomplete.message",
                    "no " + String.join(" and no ", emptyFields));
        }
    }

    private static List<String> emptyFields(@Nullable User user) {
        var fields = new ArrayList<String>(2);
        if (user == null || StringUtils.isBlank(user.getEmail())) {
            fields.add("email");
        }
        if (user == null || StringUtils.isBlank(user.getDisplayName())) {
            fields.add("display name");
        }
        return fields;
    }

    /** Whether an external system controls a field of the user that is empty. */
    private static boolean isControlledExternally(@Nullable User user) {
        if (user == null) {
            return false;
        }
        var flags = user.getExternalFlags();
        return flags.isEmailExternal() && StringUtils.isBlank(user.getEmail())
                || flags.isDisplayNameExternal() && StringUtils.isBlank(user.getDisplayName());
    }
}
