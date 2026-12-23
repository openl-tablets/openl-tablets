package org.openl.rules.webstudio.web.repository.cache;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import lombok.AccessLevel;
import lombok.Setter;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.InitializingBean;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.util.StringUtils;

@Slf4j
@Setter
public class ProjectVersionCacheManager implements InitializingBean {


    private DesignTimeRepository designRepository;

    private ProjectVersionH2CacheDB projectVersionCacheDB;

    /** The protected files of a project, which a deployment leaves out and the hash leaves out alike. */
    private ProjectFiles projectFiles = ProjectFiles.of(null, null);

    /**
     * Whether the design repository is indexed at all. Nothing is looked up while it is not: without an index
     * every lookup would hash the deployed project only to find nothing.
     */
    private boolean enabled = true;

    /** Guards the changes counted and the calculated state of the index, which they decide together. */
    private final Object stateLock = new Object();

    /** How many times the design repository changed. Guarded by {@link #stateLock}. */
    @Setter(AccessLevel.NONE)
    private long designChanges;

    /**
     * Finds the design repository revision a deployed project was built from.
     *
     * <p>A deployed project carries no reference back to its origin, so it is recognized by its content: the
     * revision returned is the latest design revision of the project whose files are the same. Deployments of
     * two design revisions with the same content are therefore indistinguishable.
     *
     * <p>The design repository is indexed in the background by {@link ProjectVersionCacheMonitor}. Until the
     * revision reaches the index it cannot be found, and a project deployed from a design repository this
     * OpenL Studio does not have is never found.
     *
     * @param project the deployed project
     * @return the design revision, or {@code null} when none matches
     */
    public @Nullable CachedProjectVersion getDesignVersionOfDeployedProject(AProject project) throws IOException {
        if (!enabled) {
            return null;
        }
        // Before anything is written: hashing the deployed project below would itself fill an emptied cache
        // and hide that the design index has to be rebuilt.
        ensureCacheIsNotEmpty();
        var hash = getProjectHash(project, ProjectVersionH2CacheDB.RepoType.DEPLOY);
        return StringUtils.isNotEmpty(hash) ? projectVersionCacheDB
                .getVersion(project.getBusinessName(), hash, ProjectVersionH2CacheDB.RepoType.DESIGN) : null;
    }

    public boolean isCacheCalculated() {
        try {
            return projectVersionCacheDB.isCacheCalculated();
        } catch (IOException e) {
            log.error("Error during project caching", e);
            return false;
        }
    }

    /**
     * Computes the content hash of a project version.
     *
     * <p>The hash is built from the content and the name of every file of the project, so two versions with
     * the same content get the same hash whatever repository holds them. The deployment manifest is left out,
     * because it is written at deploy time and describes the deployment rather than the project. The protected
     * files are left out too, because a deployment leaves them out.
     *
     * <p>Where the repository gives every file an id of its own, the hash of a single file is looked up in
     * {@code fileHashCache} by that id, so a file left untouched by a revision is read and hashed once for
     * all the versions sharing the cache. A repository whose ids change on every write, and one that has no
     * ids at all, simply never hits the cache and reads every file of every version.
     *
     * @param wsProject the project version to hash
     * @param fileHashCache file id to file content hash, shared by the versions of one project
     * @return the project content hash, an empty text when the project has no file to hash, or {@code null} when a
     * file cannot be read
     */
    @Nullable String computeHash(AProject wsProject, Map<String, String> fileHashCache) {
        var hashes = new ArrayList<String>();
        try {
            if (wsProject.getRepository().supports().folders()) {
                addFolderHashes(wsProject, fileHashCache, hashes);
            } else {
                addArchiveHashes(wsProject, hashes);
            }
        } catch (ProjectException | IOException e) {
            log.error("Error during computing hash", e);
            return null;
        }
        return hashes.isEmpty() ? ""
                : DigestUtils.sha256Hex(hashes.stream().sorted().collect(Collectors.joining()));
    }

    /**
     * Adds the hashes of the content and of the name of every file of a project stored as a folder.
     */
    private void addFolderHashes(AProject wsProject,
                                 Map<String, String> fileHashCache,
                                 List<String> hashes) throws ProjectException, IOException {
        var contentAddressable = wsProject.getRepository().supports().uniqueFileId();
        var folderPath = wsProject.getFolderPath();
        for (AProjectArtefact artefact : wsProject.getArtefacts()) {
            var fileName = artefact instanceof AProjectResource ? nameInProject(artefact, folderPath) : null;
            if (fileName != null && isHashed(fileName)) {
                hashes.add(computeFileHash((AProjectResource) artefact, contentAddressable, fileHashCache));
                hashes.add(DigestUtils.sha256Hex(fileName));
            }
        }
    }

    /** The path of a file in its project. */
    private static String nameInProject(AProjectArtefact artefact, String folderPath) {
        var fileName = artefact.getFileData().getName();
        return StringUtils.isEmpty(folderPath) ? fileName : fileName.substring(folderPath.length() + 1);
    }

    /** Whether a file of the project, by its path in the project, is deployed and so counts in the hash. */
    private boolean isHashed(String fileName) {
        return !JarFile.MANIFEST_NAME.equals(fileName) && !projectFiles.isProtected(fileName);
    }

    /**
     * Adds the hashes of the content and of the name of every entry of a project stored as an archive.
     */
    private void addArchiveHashes(AProject wsProject, List<String> hashes) throws IOException {
        var zip = wsProject.getRepository().read(wsProject.getFolderPath());
        try (var zin = new ZipInputStream(zip.getStream())) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                if (isHashed(entry.getName())) {
                    hashes.add(DigestUtils.sha256Hex(zin));
                    hashes.add(DigestUtils.sha256Hex(entry.getName()));
                }
            }
        }
    }

    /**
     * Returns the content hash of a single file, reusing the hash already computed for the same file id.
     *
     * <p>The id keys the already computed hashes: a file a revision left untouched keeps its id, so its
     * content is read and hashed only once. A file without an id is always read.
     */
    private String computeFileHash(AProjectResource resource,
                                  boolean contentAddressable,
                                  Map<String, String> fileHashCache) throws ProjectException, IOException {
        var fileId = contentAddressable ? resource.getFileData().getUniqueId() : null;
        var cached = fileId != null ? fileHashCache.get(fileId) : null;
        if (cached != null) {
            return cached;
        }
        try (var content = resource.getContent()) {
            var hash = DigestUtils.sha256Hex(content);
            if (fileId != null) {
                fileHashCache.put(fileId, hash);
            }
            return hash;
        }
    }

    /** The content hash of the version of a project, or {@code null} for a project that has no version. */
    private @Nullable String getProjectHash(AProject wsProject, ProjectVersionH2CacheDB.RepoType repoType)
            throws IOException {
        var version = wsProject.getVersion();
        if (version == null) {
            return null;
        }
        var hash = projectVersionCacheDB.getHash(wsProject.getBusinessName(),
                version.getVersionName(),
                version.getVersionInfo().getCreatedAt(),
                repoType);
        if (StringUtils.isEmpty(hash)) {
            // One version on its own: there is no sibling version to share file hashes with.
            hash = computeHash(wsProject, new HashMap<>());
            projectVersionCacheDB.insertProject(wsProject.getBusinessName(), version, hash, repoType);
        }
        return hash;
    }

    private void ensureCacheIsNotEmpty() throws IOException {
        if (projectVersionCacheDB.isCacheEmpty()) {
            projectVersionCacheDB.setCacheCalculatedState(false);
        }
    }

    /**
     * How many times the design repository changed so far. An index built after this was read is complete only while
     * it stays the same.
     */
    @Synchronized("stateLock")
    long designChanges() {
        return designChanges;
    }

    /**
     * Marks the index of the design repository complete, unless the repository changed since it was read: a revision
     * committed meanwhile may be missing from it, and the index is built again.
     *
     * @param changesSeen what {@link #designChanges()} answered before the index was read
     */
    @Synchronized("stateLock")
    void markCalculated(long changesSeen) throws IOException {
        if (designChanges == changesSeen) {
            projectVersionCacheDB.setCacheCalculatedState(true);
        }
    }

    @Synchronized("stateLock")
    private void onDesignChange() {
        designChanges++;
        try {
            projectVersionCacheDB.setCacheCalculatedState(false);
        } catch (IOException e) {
            log.error("Error during project caching", e);
        }
    }

    @Override
    public void afterPropertiesSet() {
        designRepository.addListener(this::onDesignChange);
    }

}
