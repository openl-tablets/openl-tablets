package org.openl.rules.openapi;

import java.io.IOException;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import org.openl.rules.model.scaffolding.ProjectModel;

public interface OpenAPIModelConverter {

    /**
     * Reads an OpenAPI file that stands alone, as an uploaded one.
     *
     * <p>Such a file may refer to nothing but itself and the hosts that are allowed.
     *
     * @throws RefusedReferenceException if the file refers to a remote host that is not allowed or to another file
     */
    ProjectModel extractProjectModel(String pathTo) throws IOException;

    /**
     * Reads an OpenAPI file of a project.
     *
     * <p>The file may refer to the files of its project and to the hosts that are allowed.
     *
     * @param projectFolder the folder of the project, or {@code null} for a file that stands alone
     * @throws RefusedReferenceException if the file refers to a remote host that is not allowed or to no file
     *                                   of the project
     */
    ProjectModel extractProjectModel(String pathTo, @Nullable Path projectFolder) throws IOException;

}
