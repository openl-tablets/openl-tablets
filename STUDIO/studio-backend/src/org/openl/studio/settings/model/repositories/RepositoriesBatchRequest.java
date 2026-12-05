package org.openl.studio.settings.model.repositories;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RepositoriesBatchRequest {

    @Parameter(description = "Design repositories")
    @Valid
    private RepositoriesBatchModel design;

    @Parameter(description = "Production repositories")
    @Valid
    private RepositoriesBatchModel production;

}
