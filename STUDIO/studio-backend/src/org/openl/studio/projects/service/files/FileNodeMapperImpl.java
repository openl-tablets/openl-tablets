package org.openl.studio.projects.service.files;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.repository.ProjectFiles;
import org.openl.studio.common.utils.DateTimes;
import org.openl.studio.projects.model.files.FileNode;
import org.openl.studio.projects.model.files.FolderNode;
import org.openl.studio.projects.model.files.FsNode;

/**
 * Maps project artefacts to FsNode DTOs.
 */
@Component
@RequiredArgsConstructor
class FileNodeMapperImpl implements FileNodeMapper {

    private final ProjectFiles projectFiles;

    @Override
    public FsNode map(AProjectArtefact artefact, FileRoot root) {
        var path = artefact.getInternalPath();
        var hidden = root.isProject() && projectFiles.isHidden(path);

        if (artefact.isFolder()) {
            return FolderNode.builder()
                    .path(path)
                    .hidden(hidden)
                    .build();
        }

        var builder = FileNode.builder()
                .path(path)
                .hidden(hidden);

        var fileData = artefact.getFileData();
        if (fileData != null) {
            builder.size(fileData.getSize());
            builder.lastModified(DateTimes.atUtc(fileData.getModifiedAt()));
        }

        return builder.build();
    }
}
