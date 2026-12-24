package org.openl.rules.ruleservice.publish.jaxrs;

import java.util.Arrays;

import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.rules.openapi.OpenApiReferenceGuard;
import org.openl.rules.openapi.SubtypeReferences;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResource;
import org.openl.rules.project.resolving.ProjectResourceLoader;
import org.openl.util.StringUtils;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OpenAPIFileUtils {

    private static final String OPENAPI_JSON = "openapi.json";
    private static final String OPENAPI_YAML = "openapi.yaml";
    private static final String OPENAPI_YML = "openapi.yml";

    private static ProjectResource loadProjectResource(ProjectResourceLoader projectResourceLoader,
                                                       String name) {
        var projectResources = projectResourceLoader.loadResource(name, false);
        return Arrays.stream(projectResources)
                .findFirst()
                .orElse(null);
    }

    /**
     * Reads the OpenAPI file of a project.
     *
     * @return the OpenAPI, or {@code null} if the project has no OpenAPI file or the file cannot be read
     * @throws org.openl.rules.openapi.RefusedReferenceException if the file refers to a remote host that is not
     *                                                           allowed or to no file of the project
     */
    public static @Nullable OpenAPI loadOpenAPI(
            ProjectDescriptor projectDescriptor, CompiledOpenClass compiledOpenClass) {
        var projectResourceLoader = new ProjectResourceLoader(projectDescriptor, compiledOpenClass);
        ProjectResource projectResource;
        if (projectDescriptor.getOpenapi() != null && StringUtils
                .isNotBlank(projectDescriptor.getOpenapi().getPath())) {
            projectResource = loadProjectResource(projectResourceLoader,
                    projectDescriptor.getOpenapi().getPath());
            if (projectResource == null) {
                return null;
            }
        } else {
            projectResource = loadProjectResource(projectResourceLoader, OPENAPI_JSON);
            if (projectResource == null) {
                projectResource = loadProjectResource(projectResourceLoader, OPENAPI_YAML);
            }
            if (projectResource == null) {
                projectResource = loadProjectResource(projectResourceLoader, OPENAPI_YML);
            }
        }
        if (projectResource != null) {
            var location = projectResource.getUrl().toString();
            var options = OpenApiReferenceGuard.parseOptions(location, projectDescriptor.getProjectFolder());
            var openAPI = new OpenAPIParser().readLocation(location, null, options).getOpenAPI();
            if (openAPI != null) {
                // A parameter is described by its declared type, whatever subtypes a value of it may be
                SubtypeReferences.toDeclaredTypes(openAPI);
            }
            return openAPI;
        }
        return null;
    }
}
