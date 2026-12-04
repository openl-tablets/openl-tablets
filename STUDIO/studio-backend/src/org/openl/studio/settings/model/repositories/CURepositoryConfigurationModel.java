package org.openl.studio.settings.model.repositories;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import org.openl.rules.webstudio.web.admin.RepositorySettings;
import org.openl.rules.webstudio.web.admin.RepositoryType;

@lombok.Builder(builderClassName = "Builder")
@Jacksonized
@Getter
public class CURepositoryConfigurationModel {

    @Parameter(description = "Repository ID")
    private final String id;

    @Parameter(description = "Repository name", required = true)
    @NotBlank
    private final String name;

    @Parameter(description = "Repository type", required = true)
    @NotNull
    private final RepositoryType type;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = RepositorySettings.class)
    @NotNull
    private final JsonNode settings;
}
