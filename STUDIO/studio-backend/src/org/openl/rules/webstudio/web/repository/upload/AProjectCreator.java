package org.openl.rules.webstudio.web.repository.upload;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.git.MergeConflictException;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.studio.common.exception.RestRuntimeException;
import org.openl.util.IOUtils;

@Slf4j
public abstract class AProjectCreator {


    @Getter(AccessLevel.PROTECTED)
    private final String projectName;
    @Getter
    private final String projectFolder;
    @Getter(AccessLevel.PROTECTED)
    private final UserWorkspace userWorkspace;
    @Getter
    private String createdProjectName;
    private final Map<String, String> tags;

    protected AProjectCreator(String projectName, String projectFolder, UserWorkspace userWorkspace, Map<String, String> tags) {
        this.projectName = projectName;
        this.projectFolder = projectFolder;
        this.userWorkspace = userWorkspace;
        this.tags = tags;
    }

    /**
     * @return created project
     * @throws ProjectException if creating a project is failed
     */
    public RulesProject createRulesProject() throws ProjectException {
        RulesProjectBuilder projectBuilder = null;
        try {
            projectBuilder = getProjectBuilder();
            projectBuilder.getProject().saveTags(tags);
            projectBuilder.save();
            createdProjectName = projectBuilder.getCreateProjectName();
            return projectBuilder.getProject();
        } catch (RestRuntimeException e) {
            // A request refused for what it holds, such as a file name, is answered with the reason. It is refused
            // while the project is built, and the builder that refuses it cancels itself.
            throw e;
        } catch (Exception e) {
            var cause = e.getCause();
            if (projectBuilder != null && cause instanceof MergeConflictException) {
                log.debug("Failed to save the project because of merge conflict.", cause);
                // Try to save second time. It should resolve the issue if conflict in openl-projects.properties file.
                try {
                    projectBuilder.save();
                    createdProjectName = projectBuilder.getCreateProjectName();
                    return projectBuilder.getProject();
                } catch (Exception ex) {
                    projectBuilder.cancel();
                    throw new ProjectException("Project creating is failed.", ex);
                }
            } else {
                if (projectBuilder != null) {
                    projectBuilder.cancel();
                }
                throw new ProjectException("Project creating is failed.", e);
            }
        }
    }

    protected InputStream changeFileIfNeeded(String fileName, InputStream inputStream) throws ProjectException {
        if (ProjectDescriptor.FILE_NAME.equals(fileName)) {
            // Read the stream to memory and try to parse it and then change project name. If it cannot be parsed return
            // original rules.xml.
            var outputStream = new ByteArrayOutputStream();
            try {
                IOUtils.copyAndClose(inputStream, outputStream);
            } catch (IOException e) {
                throw new ProjectException(e.getMessage(), e);
            }
            var copy = new ByteArrayInputStream(outputStream.toByteArray());

            try {
                ProjectDescriptor projectDescriptor = ProjectDescriptor.read(copy);
                projectDescriptor.setName(getProjectName());
                return new ByteArrayInputStream(projectDescriptor.toBytes());
            } catch (Exception e) {
                log.warn(e.getMessage(), e);
                copy.reset();
                return copy;
            }
        } else {
            return inputStream;
        }
    }

    protected abstract RulesProjectBuilder getProjectBuilder() throws ProjectException;

    public abstract void destroy();

}
