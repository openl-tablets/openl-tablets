package org.openl.studio.projects.service;

import java.util.Collection;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.Repository;
import org.openl.util.FileTypeHelper;

/**
 * Tells whether the files of a project still make it a project of its design repository.
 *
 * <p>A project the files do not make is gone from the design repository once they are written there, so the change
 * deletes the project.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProjectDiscovery {

    /**
     * Whether the files make a project of the design repository.
     *
     * <p>A repository with folders finds a folder as a project by the {@code rules.xml} right in it. While projects are
     * detected by their Excel files, an Excel file right in the folder makes it a project too. A repository without
     * folders keeps a project as an archive, which is a project while it holds any file. So is a project without a
     * design repository.
     *
     * @param files              the files of the project
     * @param design             the design repository of the project, or {@code null} for none
     * @param detectByExcelFiles whether a folder is found as a project by its Excel files
     */
    public static boolean isFound(Collection<? extends AProjectArtefact> files,
                                  @Nullable Repository design,
                                  boolean detectByExcelFiles) {
        if (design == null || !design.supports().folders()) {
            return !files.isEmpty();
        }
        return files.stream()
                .map(AProjectArtefact::getInternalPath)
                .anyMatch(path -> ProjectDescriptor.FILE_NAME.equals(path)
                        || detectByExcelFiles && isRootWorkbook(path));
    }

    /** Whether the path in the project folder names an Excel workbook right in the folder. */
    public static boolean isRootWorkbook(String path) {
        return path.indexOf('/') < 0 && FileTypeHelper.isExcelFile(path);
    }
}
