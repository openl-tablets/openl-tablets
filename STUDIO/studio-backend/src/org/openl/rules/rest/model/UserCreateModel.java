package org.openl.rules.rest.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;

import org.openl.rules.rest.validation.InternalPasswordConstraint;
import org.openl.rules.rest.validation.UsernameExistsConstraint;
import org.openl.rules.security.standalone.persistence.UsernameConstraints;

public class UserCreateModel extends UserEditModel {

    @Getter
    @NotBlank
    @Size(max = 25, message = "{openl.constraints.size.max.message}")
    @UsernameConstraints
    @UsernameExistsConstraint
    @Parameter(description = "Username", example = "jdoe")
    private String username;

    @Getter
    @InternalPasswordConstraint
    private InternalPasswordModel internalPassword;

    public UserCreateModel setUsername(String username) {
        this.username = username;
        return this;
    }

    public UserCreateModel setInternalPassword(InternalPasswordModel internalPassword) {
        this.internalPassword = internalPassword;
        return this;
    }

}
