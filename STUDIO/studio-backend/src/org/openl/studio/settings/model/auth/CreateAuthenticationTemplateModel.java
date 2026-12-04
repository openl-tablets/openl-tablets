package org.openl.studio.settings.model.auth;

import jakarta.validation.constraints.NotNull;

import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import org.openl.rules.webstudio.web.admin.security.UserMode;

@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class CreateAuthenticationTemplateModel {

    @Getter
    @NotNull
    private final UserMode userMode;
}
