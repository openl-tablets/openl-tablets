package org.openl.rules.rest.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

@Getter
@Setter
@Accessors(chain = true)
public class ChangePasswordModel {

    @Parameter(description = "New password")
    private String newPassword;

    @Parameter(description = "Confirm password")
    private String confirmPassword;

    @Parameter(description = "Current password")
    private String currentPassword;
}
