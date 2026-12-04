package org.openl.rules.webstudio.web.repository;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.ProjectDependencyDescriptor;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.webstudio.dependencies.ProjectPom;
import org.openl.rules.webstudio.dependencies.ProjectPoms;
import org.openl.security.acl.repository.SecureRepository;
import org.openl.util.StringUtils;

/**
 * Resolves specified OpenL project revision's dependencies.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ProjectDescriptorArtefactResolver {

    static final String CACHE_NAME = "projectDescriptors";
    /** The descriptors of the committed revisions of {@code rules.xml}, which never change. */
    static final String COMMITTED_CACHE_NAME = "committedProjectDescriptors";

    private final CacheManager cacheManager;

    /**
     * The descriptor of the project, or {@code null} when the project has no {@code rules.xml}.
     *
     * <p>A committed revision of a {@code rules.xml} is the same for every user, so its descriptor is kept. In a
     * repository of folders and versions, as Git and Azure Blob Storage are, the file is read by its path in the
     * revision rather than by listing the files of the project, and its descriptor is kept by the folder of the
     * revision: the branches of a Git repository that hold the same project folder share it. Elsewhere it is kept a
     * while by the repository, the project and its revision.
     *
     * <p>A modified working copy is read fresh: its {@code rules.xml} can change in place without a new revision, and
     * it must not be shared between users.
     */
    private @Nullable ProjectDescriptor getProjectDescriptor(AProject project) throws ProjectException {
        var fileData = project.getFileData();
        if (fileData == null) {
            return null;
        }
        var version = fileData.getVersion();
        if (version == null || project.isModified()) {
            return readArtefact(project);
        }
        var repository = project.getRepository();
        var features = repository.supports();
        if (features.folders() && features.versions()) {
            // The id of a folder, the tree of Git, names its content whatever names its revision: a tag may move
            var folderId = fileData.getUniqueId();
            return readCommitted(project, repository, folderId == null ? '@' + version : '^' + folderId, version);
        }
        var cacheKey = repository.getId() + '/' + project.getName() + '@' + version;
        return cached(CACHE_NAME, cacheKey, () -> readArtefact(project));
    }

    /**
     * Reads the {@code rules.xml} of the revision by its path. A revision asked again is answered without reading the
     * repository.
     *
     * <p>A {@code rules.xml} the user may not read counts as none, as the listing of the project leaves it out, even
     * when another user has read it: the permission is asked before a kept descriptor is taken.
     *
     * @param revision what names the content of the project: the id of its folder, or else its version
     */
    private @Nullable ProjectDescriptor readCommitted(AProject project,
                                                      Repository repository,
                                                      String revision,
                                                      String version) throws ProjectException {
        var path = project.getFolderPath() + '/' + ProjectDescriptor.FILE_NAME;
        var source = readableSource(repository, path);
        if (source == null) {
            return null;
        }
        var name = descriptorPath(project);
        return cached(COMMITTED_CACHE_NAME,
                repository.getId() + '/' + path + revision,
                () -> readHistory(source, path, version, name));
    }

    /**
     * The repository to read the file from once the user may read it, or {@code null} when the user may not. The
     * permission is asked once: the file is read past it.
     */
    private static @Nullable Repository readableSource(Repository repository, String path) {
        if (repository instanceof SecureRepository secure) {
            return secure.canRead(path) ? secure.getOriginal() : null;
        }
        return repository;
    }

    /**
     * @param name the file the descriptor is told by when it is not valid
     */
    private static @Nullable ProjectDescriptor readHistory(Repository repository,
                                                           String path,
                                                           String version,
                                                           String name) throws ProjectException {
        try (var item = repository.readHistory(path, version)) {
            var content = item == null ? null : item.getStream();
            // For performance reasons assume that if there is no rules.xml then there are no project
            // dependencies and the project name is taken from the project folder name.
            return content == null ? null : ProjectDescriptor.read(content, name);
        } catch (AccessDeniedException e) {
            log.debug("The descriptor '{}' is not readable: {}", path, e.getMessage());
            return null;
        } catch (IOException e) {
            throw new ProjectException("Cannot read the file ''{0}''", e, path);
        }
    }

    private static @Nullable ProjectDescriptor readArtefact(AProject project) throws ProjectException {
        if (!project.hasArtefact(ProjectDescriptor.FILE_NAME)) {
            // For performance reasons assume that if there is no rules.xml then there are no project
            // dependencies and the project name is taken from the project folder name.
            return null;
        }
        if (project.getArtefact(ProjectDescriptor.FILE_NAME) instanceof AProjectResource resource) {
            try (var content = resource.getContent()) {
                return ProjectDescriptor.read(content, descriptorPath(project));
            } catch (IOException e) {
                throw new ProjectException("Cannot read the file ''{0}''", e, descriptorPath(project));
            }
        }
        return null;
    }

    private static String descriptorPath(AProject project) {
        return project.getRealPath() + "/" + ProjectDescriptor.FILE_NAME;
    }

    /**
     * The descriptor kept by the key, read and kept when it is not kept yet. A descriptor that cannot be read is not
     * kept.
     */
    private @Nullable ProjectDescriptor cached(String cacheName,
                                               String cacheKey,
                                               DescriptorReader reader) throws ProjectException {
        var cache = cacheManager.getCache(cacheName);
        if (cache != null) {
            var known = cache.get(cacheKey, ProjectDescriptor.class);
            if (known != null) {
                return known;
            }
        }
        var descriptor = reader.read();
        if (cache != null && descriptor != null) {
            cache.put(cacheKey, descriptor);
        }
        return descriptor;
    }

    @FunctionalInterface
    private interface DescriptorReader {
        @Nullable ProjectDescriptor read() throws ProjectException;
    }

    public List<ProjectDependencyDescriptor> getDependencies(AProject project) throws ProjectException {
        var pd = getProjectDescriptor(project);
        return (pd != null && pd.getDependencies() != null) ? pd.getDependencies() : List.of();
    }

    /**
     * The {@code pom.xml} of the project, as the revision of the project holds it.
     *
     * <p>A project of a design repository reads the POMs it names by a relative path, such as a parent of a build of
     * several modules, from the repository at the same revision ({@link ProjectPoms}); one without a {@code pom.xml}
     * below an anchor has the one the OpenL Maven Plugin builds it with. Another project reads its {@code pom.xml} as
     * any of its files, and every other POM from the Maven repository.
     *
     * @return the {@code pom.xml}, or {@code null} when the project has none and no anchor is above it
     */
    public @Nullable ProjectPom getPom(AProject project) throws ProjectException, IOException {
        return project instanceof RulesProject rulesProject && !rulesProject.isLocalOnly()
                ? ProjectPoms.inRepository(rulesProject, null, getDependencies(project))
                : ProjectPoms.inArchive(project);
    }

    public String getLogicalName(AProject project) {
        ProjectDescriptor pd = null;
        try {
            pd = getProjectDescriptor(project);
        } catch (Exception e) {
            // Error in user data, not application logic - debug log level will be used
            log.warn("Cannot get project descriptor for project '{}'. Physical project name will be used. Cause: {}",
                    project.getName(),
                    e.getMessage(),
                    e);
        }
        if (pd != null && StringUtils.isNotBlank(pd.getName())) {
            return pd.getName();
        }
        // rules.xml is absent or does not declare a name - fall back to the physical project folder name
        var actualPath = project.getRealPath();
        return actualPath.substring(actualPath.lastIndexOf('/') + 1);
    }
}
