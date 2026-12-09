package org.openl.rules.rest.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import org.openl.rules.security.UserExternalFlags;

@Getter
@Setter
@Accessors(chain = true)
public class UserProfileModel extends UserInfoModel {

    @Parameter(description = "Username")
    private String username;

    private UserExternalFlags externalFlags;

    private boolean administrator;
}
