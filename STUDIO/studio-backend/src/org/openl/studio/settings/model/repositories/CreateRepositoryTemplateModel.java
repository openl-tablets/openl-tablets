package org.openl.studio.settings.model.repositories;

import jakarta.validation.constraints.NotNull;

import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import org.openl.rules.webstudio.web.admin.RepositoryType;

@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class CreateRepositoryTemplateModel {

    @Getter
    @NotNull
    private final RepositoryType type;
}
