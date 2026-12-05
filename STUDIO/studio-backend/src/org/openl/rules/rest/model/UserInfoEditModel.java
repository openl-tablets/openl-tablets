package org.openl.rules.rest.model;

import jakarta.validation.constraints.NotBlank;

public class UserInfoEditModel extends UserInfoModel {

    @Override
    @NotBlank
    public String getEmail() {
        return super.getEmail();
    }

    @Override
    @NotBlank
    public String getDisplayName() {
        return super.getDisplayName();
    }
}
