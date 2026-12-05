package org.openl.studio.settings.model.repositories;

import java.util.List;
import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RepositoriesBatchModel {

    @Parameter(description = "List of repository settings to create or update")
    @Valid
    private List<CURepositoryConfigurationModel> createOrUpdate;

    @Parameter(description = "List of repository IDs to delete")
    private List<String> delete;
}
