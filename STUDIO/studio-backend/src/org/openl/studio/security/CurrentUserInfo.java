package org.openl.studio.security;

import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Tells the name of the user signed in to the current request.
 *
 * @author Andrey Naumenko
 */
public class CurrentUserInfo {
    /**
     * Currently logged in user.
     */
    public String getUserName() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? null : authentication.getName();
    }

}
