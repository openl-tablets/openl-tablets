package org.openl.studio.deployment.model;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.jackson.Jacksonized;

import org.openl.rules.rest.validation.ProjectNameConstraint;
import org.openl.rules.workspace.ProjectId;

@lombok.Builder(builderClassName = "Builder")
@Jacksonized
@Schema(description = "Deploy project request model")
public class DeployProjectModel {

    private static final String FIELD_PROD_REPO_ID_DESC = "Production repository id";
    private static final String FIELD_DEPLOYMENT_NAME_DESC = "Deployment name";
    private static final String FIELD_PROJECT_ID_DESC = "Project identifier to deploy";
    private static final String FIELD_DEPLOYMENT_COMMENT_DESC = "Deployment reason comment";
    private static final String FIELD_DEPENDENCY_SOURCE_DESC = "Where a dependency project both a design "
            + "repository and the Maven repository have is taken from: REPOSITORY, the default, or MAVEN";

    @Parameter(description = FIELD_PROD_REPO_ID_DESC, required = true)
    public final String productionRepositoryId;

    @Parameter(description = FIELD_DEPLOYMENT_NAME_DESC, required = true)
    @ProjectNameConstraint
    public final String deploymentName;

    @Parameter(description = FIELD_PROJECT_ID_DESC, required = true)
    public final ProjectId projectId;

    @Parameter(description = FIELD_DEPLOYMENT_COMMENT_DESC)
    public final String comment;

    @Parameter(description = FIELD_DEPENDENCY_SOURCE_DESC)
    public final DependencySource dependencySource;
}
