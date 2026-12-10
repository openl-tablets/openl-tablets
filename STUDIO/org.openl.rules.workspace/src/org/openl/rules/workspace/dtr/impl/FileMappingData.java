package org.openl.rules.workspace.dtr.impl;

import java.util.function.UnaryOperator;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.repository.api.AdditionalData;
import org.openl.rules.repository.api.FileData;
import org.openl.util.StringUtils;

public class FileMappingData implements AdditionalData<FileMappingData> {
    @Getter
    @Setter
    private String externalPath;
    @Getter
    private final String internalPath;

    public FileMappingData(String externalPath, String internalPath) {
        this.externalPath = externalPath;
        this.internalPath = StringUtils.trimToEmpty(internalPath);
    }

    /**
     * Maps a project to its place inside a non-flat repository.
     *
     * @param externalPath path the project is addressed by outside the repository
     * @param folder       folder inside the repository, with or without a trailing slash; empty for the root
     * @param projectName  name of the project, which becomes the last segment of the path
     */
    public static FileMappingData forProject(String externalPath, String folder, String projectName) {
        return new FileMappingData(externalPath, internalPath(folder, projectName));
    }

    /**
     * The path a project takes inside a non-flat repository — its folder followed by its name.
     *
     * <p>The folder is normalized first: back slashes become forward ones, leading slashes are dropped and a
     * separator is added when the folder does not end with one. A blank folder puts the project in the root.
     */
    public static String internalPath(String folder, String projectName) {
        var normalized = StringUtils.trimToEmpty(folder).replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (!normalized.isEmpty() && !normalized.endsWith("/")) {
            normalized += "/";
        }
        return normalized + StringUtils.trimToEmpty(projectName);
    }

    /**
     * The path of a file inside its repository.
     *
     * <p>A file of a non-flat repository carries the path its mapping gives. Any other file is found by its name.
     *
     * @param data the file
     * @return the internal path of the file, or its name when the file has no mapping
     */
    public static String internalPathOf(FileData data) {
        var mapping = data.getAdditionalData(FileMappingData.class);
        return mapping != null ? mapping.getInternalPath() : data.getName();
    }

    @Override
    public FileMappingData convertPaths(UnaryOperator<String> converter) {
        // We don't need to convert internalPath so return this.
        return this;
    }
}
