package org.openl.rules.project.abstraction;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Date;

import lombok.Setter;

import org.openl.rules.common.CommonUser;
import org.openl.rules.common.ProjectException;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.util.IOUtils;

public class AProjectResource extends AProjectArtefact implements IProjectResource {
    @Setter
    private ResourceTransformer resourceTransformer;

    public AProjectResource(AProject project, Repository repository, FileData fileData) {
        super(project, repository, fileData);
    }

    /**
     * Opens the content of the file.
     *
     * @throws ProjectException when the content cannot be read; a file the repository does not hold any more, such
     *                          as one deleted by another program, is told by a {@link FileNotFoundException} cause
     */
    @Override
    public InputStream getContent() throws ProjectException {
        try {
            var name = getFileData().getName();
            var item = isHistoric()
                    ? getRepository().readHistory(name, getFileData().getVersion())
                    : getRepository().read(name);
            if (item == null) {
                throw new FileNotFoundException("File '%s' is not found.".formatted(name));
            }
            return item.getStream();
        } catch (IOException ex) {
            throw new ProjectException(ex.getMessage(), ex);
        }
    }

    public void setContent(InputStream inputStream) throws ProjectException {
        try {
            getProject().tryLockOrThrow();

            var fd = getFileData();
            fd.setModifiedAt(new Date());

            setFileData(getRepository().save(fd, inputStream));
        } catch (IOException ex) {
            throw new ProjectException("Cannot set content", ex);
        } finally {
            IOUtils.closeQuietly(inputStream);
        }
    }

    @Override
    public boolean isFolder() {
        return false;
    }

    @Override
    public void update(AProjectArtefact artefact, CommonUser user) throws ProjectException {
        super.update(artefact, user);
        var resource = (AProjectResource) artefact;
        setContent(resourceTransformer != null ? resourceTransformer.transform(resource) : resource.getContent());
    }
}
