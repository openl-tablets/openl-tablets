package org.openl.rules.rest.model;

import java.util.Set;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

@Getter
@Setter
@Accessors(chain = true)
public class UserEditModel extends UserInfoModel {

    @Size(max = 25, message = "{openl.constraints.size.max.message}")
    @Parameter(description = "Password", example = "qwerty")
    private String password;

    @Parameter(description = "Assigned Groups")
    private Set<String> groups;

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
