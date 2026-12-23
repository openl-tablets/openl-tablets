package org.openl.studio.repositories.model;

import jakarta.validation.constraints.NotBlank;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

import org.openl.rules.rest.validation.PathConstraint;
import org.openl.rules.rest.validation.ProjectNameConstraint;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.util.StringUtils;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CreateUpdateProjectModel {

    @NotBlank
    private final String repoName;
    @NotBlank
    private final String author;

    @NotBlank(message = "{openl.constraints.not-blank.project-name.message}")
    @ProjectNameConstraint
    private final String projectName;

    @PathConstraint
    private final String path;
    private final String comment;
    private final boolean overwrite;
    private final String branch;
    /**
     * The folder of the project inside a repository that keeps projects in folders.
     */
    private final String fullPath;

    /**
     * A project from an archive. The path is the folder of the project itself. The name of the folder can be
     * different from the name of the project.
     */
    public CreateUpdateProjectModel(String repoName,
                                    String author,
                                    String projectName,
                                    String path,
                                    String comment,
                                    boolean overwrite) {
        this(repoName, author, projectName, path, comment, overwrite, null);
    }

    public CreateUpdateProjectModel(String repoName,
                                    String author,
                                    String projectName,
                                    String path,
                                    String comment,
                                    boolean overwrite,
                                    String branch) {
        this(repoName, author, projectName, normalizePath(path), comment, overwrite, StringUtils.trimToNull(branch),
                StringUtils.isEmpty(path) ? projectName : normalizePath(path));
    }

    /**
     * A new project from files, from a template or from another project. The path is the parent folder. The folder of the
     * project has the name of the project. Such a project never overwrites another one.
     */
    public static CreateUpdateProjectModel inFolder(String repoName,
                                                    String author,
                                                    String projectName,
                                                    String path,
                                                    String comment,
                                                    String branch) {
        return new CreateUpdateProjectModel(repoName, author, projectName, normalizePath(path), comment, false,
                StringUtils.trimToNull(branch), FileMappingData.internalPath(path, projectName));
    }

    private static String normalizePath(String path) {
        if (StringUtils.isEmpty(path)) {
            return path;
        }
        return path.replace('\\', '/');
    }
}
