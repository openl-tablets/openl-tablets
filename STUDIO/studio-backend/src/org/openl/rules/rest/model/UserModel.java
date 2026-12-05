package org.openl.rules.rest.model;

import java.time.Instant;
import java.util.Set;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;

import org.openl.rules.security.UserExternalFlags;

@Getter
public class UserModel extends UserCreateModel {

    @Parameter(description = "Current user marker")
    private boolean currentUser;

    @Parameter(description = "Superuser marker")
    private boolean superUser;

    @Parameter(description = "Unsafe password marker")
    private boolean unsafePassword;
    private UserExternalFlags externalFlags;

    @Parameter(description = "Number of external groups which is unknown by OpenL Studio")
    private Long notMatchedExternalGroupsCount;

    @Parameter(description = "User online marker")
    private boolean online;

    @Parameter(description = "Time of the last successful sign-in")
    private Instant lastLoginTime;

    private Set<GroupModel> userGroups;

    public UserModel setUserGroups(Set<GroupModel> userGroups) {
        this.userGroups = userGroups;
        return this;
    }

    public UserModel setCurrentUser(boolean currentUser) {
        this.currentUser = currentUser;
        return this;
    }

    public UserModel setSuperUser(boolean superUser) {
        this.superUser = superUser;
        return this;
    }

    public UserModel setUnsafePassword(boolean unsafePassword) {
        this.unsafePassword = unsafePassword;
        return this;
    }

    public UserModel setExternalFlags(UserExternalFlags externalFlags) {
        this.externalFlags = externalFlags;
        return this;
    }

    public UserModel setNotMatchedExternalGroupsCount(Long notMatchedExternalGroupsCount) {
        this.notMatchedExternalGroupsCount = notMatchedExternalGroupsCount;
        return this;
    }

    public UserModel setOnline(boolean online) {
        this.online = online;
        return this;
    }

    public UserModel setLastLoginTime(Instant lastLoginTime) {
        this.lastLoginTime = lastLoginTime;
        return this;
    }
}
