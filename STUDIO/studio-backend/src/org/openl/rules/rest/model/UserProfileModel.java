package org.openl.rules.rest.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;

import org.openl.rules.security.UserExternalFlags;

@Getter
public class UserProfileModel extends UserInfoModel {

    @Parameter(description = "Username")
    private String username;

    private UserExternalFlags externalFlags;

    private boolean administrator;

    public UserProfileModel setUsername(String username) {
        this.username = username;
        return this;
    }

    public UserProfileModel setExternalFlags(UserExternalFlags externalFlags) {
        this.externalFlags = externalFlags;
        return this;
    }

    public UserProfileModel setAdministrator(boolean administrator) {
        this.administrator = administrator;
        return this;
    }
}
