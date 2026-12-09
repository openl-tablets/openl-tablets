package org.openl.rules.webstudio.web;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
import org.openl.util.IOUtils;

@RequiredArgsConstructor
@Slf4j
public class CopyProjectTransformer implements ResourceTransformer {
    private final String newProjectName;

    @Override
    public InputStream transform(AProjectResource resource) throws ProjectException {
        if (isProjectDescriptor(resource)) {
            // Read the stream to memory and try to parse it and then change project name. If it cannot be parsed return
            // original rules.xml.
            var outputStream = new ByteArrayOutputStream();
            try {
                IOUtils.copyAndClose(resource.getContent(), outputStream);
            } catch (IOException e) {
                throw new ProjectException(e.getMessage(), e);
            }
            var copy = new ByteArrayInputStream(outputStream.toByteArray());

            try {
                ProjectDescriptor projectDescriptor = ProjectDescriptor.read(copy);
                projectDescriptor.setName(newProjectName);
                return new ByteArrayInputStream(projectDescriptor.toBytes());
            } catch (Exception e) {
                log.warn(e.getMessage(), e);
                copy.reset();
                return copy;
            }
        }

        return resource.getContent();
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
