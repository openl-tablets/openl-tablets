package org.openl.rules.workspace.dtr;

import java.util.List;

/**
 * The projects that were added to a design repository on the file system of the server or removed from it outside
 * OpenL Studio, such as by another program on disk.
 *
 * <p>A scan of the repository tells them: the projects it finds that the scan before it did not, and the other way
 * round. The projects OpenL Studio creates or deletes itself are not among them.
 *
 * @param repositoryId the design repository
 * @param added        the projects the repository holds now and did not hold before
 * @param removed      the projects the repository held before and does not hold now
 */
public record ProjectsChangedOutside(String repositoryId, List<Project> added, List<Project> removed) {

    public ProjectsChangedOutside {
        added = List.copyOf(added);
        removed = List.copyOf(removed);
    }

    /** Tells whether no project was added or removed. */
    public boolean isEmpty() {
        return added.isEmpty() && removed.isEmpty();
    }

    /**
     * A project of the repository.
     *
     * @param name the name of the project, as its descriptor declares it or as its folder is named
     * @param path the folder of the project in the repository
     */
    public record Project(String name, String path) {
    }
}
