package org.openl.rules.rest.model;

import java.time.Instant;
import java.util.Set;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import org.openl.rules.security.UserExternalFlags;

@Getter
@Setter
@Accessors(chain = true)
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
}
