package org.openl.rules.webstudio.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.ResourceTransformer;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.FileItem;

@RequiredArgsConstructor
@Slf4j
public class CopyProjectTransformer implements ResourceTransformer {
    private final String newProjectName;

    @Override
    public InputStream transform(AProjectResource resource) throws ProjectException {
        if (isProjectDescriptor(resource)) {
            return withProjectName(resource.getContent(), newProjectName);
        }
        return resource.getContent();
    }

    /**
     * Gives a project descriptor the name of the project.
     *
     * <p>The descriptor is read and written anew with the new name. A content that cannot be read as a descriptor
     * is returned as it is. The given stream is closed.
     *
     * @param descriptor  the content of a {@code rules.xml}
     * @param projectName the name to give the project
     * @return the content of the descriptor with the new name
     * @throws ProjectException when the content cannot be read
     */
    public static InputStream withProjectName(InputStream descriptor, String projectName) throws ProjectException {
        byte[] content;
        try (descriptor) {
            content = descriptor.readAllBytes();
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        }
        try {
            var projectDescriptor = ProjectDescriptor.read(new ByteArrayInputStream(content));
            if (projectDescriptor == null) {
                // The reason is logged where the descriptor is read
                return new ByteArrayInputStream(content);
            }
            projectDescriptor.setName(projectName);
            return new ByteArrayInputStream(projectDescriptor.toBytes());
        } catch (Exception e) {
            log.warn(e.getMessage(), e);
            return new ByteArrayInputStream(content);
        }
    }

    private boolean isProjectDescriptor(AProjectResource resource) {
        return ProjectDescriptor.FILE_NAME.equals(resource.getInternalPath());
    }

    /** The files are written as they are: a copy keeps the tags of the project it copies. */
    @Override
    public List<FileItem> transformChangedFiles(String rootPath, List<FileItem> changes) {
        return changes;
    }
}
