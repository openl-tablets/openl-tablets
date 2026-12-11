package org.openl.rules.project.abstraction;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Setter;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.common.CommonUser;
import org.openl.rules.common.ProjectException;
import org.openl.rules.common.impl.ArtefactPathImpl;
import org.openl.rules.project.impl.local.LocalChanges;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.util.IOUtils;

@Slf4j
public class AProjectFolder extends AProjectArtefact implements IProjectFolder {

    private Map<String, AProjectArtefact> artefacts;
    @Getter
    private ResourceTransformer resourceTransformer;
    @Getter
    @Setter
    private String folderPath;
    @Getter
    @Setter
    private String historyVersion;

    public AProjectFolder(AProject project, Repository repository, String folderPath, String historyVersion) {
        super(project, repository, null);
        if (folderPath.startsWith("/")) {
            folderPath = folderPath.substring(1);
        }
        this.folderPath = folderPath;
        this.historyVersion = historyVersion;
    }

    /**
     * Create a folder with pre-initialised content. The folder keeps a copy of the given artefacts.
     *
     * @param artefacts pre-initialized artefact collection
     */
    public AProjectFolder(Map<String, AProjectArtefact> artefacts,
                          AProject project,
                          Repository repository,
                          String folderPath) {
        this(project, repository, folderPath, null);
        this.artefacts = new ConcurrentHashMap<>(artefacts);
    }

    @Override
    public String getName() {
        return folderPath.substring(folderPath.lastIndexOf('/') + 1);
    }

    @Override
    public AProjectArtefact getArtefact(String name) throws ProjectException {
        var artefact = getArtefactsInternal().get(name);
        if (artefact == null) {
            throw new ProjectException("Cannot find project artefact ''{0}''", null, name);
        }

        return artefact;
    }

    void deleteArtefact(String name) throws ProjectException {
        getProject().tryLockOrThrow();

        getArtefact(name).delete();
        getArtefactsInternal().remove(name);
    }

    public boolean hasArtefact(String name) {
        return getArtefactsInternal().containsKey(name);
    }

    public AProjectFolder addFolder(String name) throws ProjectException {
        getProject().tryLockOrThrow();

        var createdFolder = new AProjectFolder(getProject(), getRepository(), folderPath + "/" + name, null);
        getArtefactsInternal().put(name, createdFolder);
        createdFolder.setResourceTransformer(resourceTransformer);
        return createdFolder;
    }

    public AProjectResource addResource(String name, InputStream content) throws ProjectException {
        try {
            getProject().tryLockOrThrow();

            var fileData = new FileData();
            var fullName = folderPath + "/" + name;
            fileData.setName(fullName);
            var repository = getRepository();
            if (repository.check(fullName) != null) {
                throw new ProjectException("The file '%s' exists in the folder.".formatted(name),
                        new IOException());
            }
            fileData = repository.save(fileData, content);
            var createdResource = new AProjectResource(getProject(), repository, fileData);
            getArtefactsInternal().put(name, createdResource);
            return createdResource;
        } catch (IOException ex) {
            throw new ProjectException("Cannot add a resource", ex);
        } finally {
            IOUtils.closeQuietly(content);
        }
    }

    /**
     * Adds artefact to the folder creating needed subfolders (parent folders for artefact)
     *
     * @param artefact artefact to add
     */
    public void addArtefact(AProjectArtefact artefact) {
        Map<String, AProjectArtefact> artefactsInternal = getArtefactsInternal();
        if (artefact instanceof AProjectFolder) {
            // Add folders as is. They are split to sub-folders already.
            artefactsInternal.put(artefact.getName(), artefact);
            return;
        }

        var path = getFolderPath();
        var artefactPath = artefact.getFileData().getName();

        var subFolderNameStart = path.length() + 1;
        var subFolderNameEnd = artefactPath.indexOf('/', subFolderNameStart);
        if (subFolderNameEnd > -1) {
            // Has subfolder
            var name = artefactPath.substring(subFolderNameStart, subFolderNameEnd);
            var folder = (AProjectFolder) artefactsInternal.computeIfAbsent(name,
                    k -> new AProjectFolder(new HashMap<>(),
                            artefact.getProject(),
                            artefact.getRepository(),
                            path + "/" + name));
            folder.addArtefact(artefact);
        } else {
            artefactsInternal.put(artefact.getName(), artefact);
        }
    }

    /**
     * Returns the files of a project in one tree of folders, each file in the folders its path names.
     *
     * <p>The tree holds the files the project read and the files written into it since. A folder added since that
     * holds no file yet is in the tree too.
     *
     * <p>The tree is built anew, so the folders of the project are not changed. The order in which the project keeps
     * its files and the folders added to it does not change the tree.
     */
    public static AProjectFolder treeOf(AProject project) {
        var tree = new AProjectFolder(new HashMap<>(), project.getProject(), project.getRepository(),
                project.getFolderPath());
        project.getArtefacts().forEach(tree::addCopyOf);
        return tree;
    }

    /** Adds the files of an artefact to the tree, and a folder of its own for a folder that holds none. */
    private void addCopyOf(AProjectArtefact artefact) {
        if (!(artefact instanceof AProjectFolder folder)) {
            addArtefact(artefact);
            return;
        }
        var held = folder.getArtefacts();
        if (held.isEmpty()) {
            folderAt(folder.getFolderPath());
        } else {
            held.forEach(this::addCopyOf);
        }
    }

    /** The folder of the tree at a path, the folders on the way added when they are missing. */
    private void folderAt(String path) {
        if (path.length() <= folderPath.length()) {
            return;
        }
        var folder = this;
        for (var name : path.substring(folderPath.length() + 1).split("/")) {
            var parent = folder;
            folder = (AProjectFolder) parent.getArtefactsInternal()
                    .computeIfAbsent(name, key -> new AProjectFolder(new HashMap<>(), parent.getProject(),
                            parent.getRepository(), parent.folderPath + "/" + key));
        }
    }

    public synchronized Collection<AProjectArtefact> getArtefacts() {
        return getArtefactsInternal().values();
    }

    @Override
    public boolean isFolder() {
        return true;
    }

    @Override
    public void update(AProjectArtefact newFolder, CommonUser user) throws ProjectException {
        super.update(newFolder, user);
        if (this.isFolder()) {
            var from = (AProjectFolder) newFolder;
            var diff = from.getRepository().supports().uniqueFileId() && getRepository().supports().uniqueFileId();
            saveChanges(diff ? ChangesetType.DIFF : ChangesetType.FULL, user, changes -> {
                if (diff) {
                    return findDiffChanges(from, changes);
                }
                findChanges(from, changes);
                return null;
            });
        }
    }

    /**
     * Writes into this folder only the files changed in the given folder, and leaves every other file of it as it is.
     *
     * <p>A file added or modified in the given folder is written here, and a file deleted there is deleted here. A
     * file of this folder the given one has not changed keeps what it holds, so a change another program made to it
     * stays, and so does a file another program added. A file the changes name as deleted but this folder no longer
     * holds is skipped.
     *
     * @param from    the folder the changed files are read from
     * @param changed the changed files, by their paths relative to the folder
     * @param user    the author of the change
     * @throws ProjectException if a file cannot be read or written
     */
    public void update(AProjectFolder from, LocalChanges changed, @Nullable CommonUser user) throws ProjectException {
        super.update(from, user);
        saveChanges(ChangesetType.DIFF, user, changes -> {
            var transformer = getResourceTransformer();
            var fromPath = from.getFolderPath();
            var toPath = getFolderPath();
            for (var path : Stream.concat(changed.added().stream(), changed.modified().stream()).toList()) {
                changes.add(new FileItem(toPath + path, readContent(from, fromPath + path, null, transformer)));
            }
            for (var path : changed.deleted()) {
                var deleted = getRepository().check(toPath + path);
                if (deleted != null) {
                    changes.add(new FileItem(deleted, null));
                }
            }
            return null;
        });
    }

    /** Collects the files a save writes, and answers the version of the folder they are read from, if it has one. */
    @FunctionalInterface
    private interface ChangeCollector {
        @Nullable String collect(List<FileItem> changes) throws IOException, ProjectException;
    }

    /**
     * Saves into this folder the files the collector gathers, as the resource transformer of this folder writes them,
     * and keeps what the repository answers. The content of every file is closed whatever happens.
     */
    private void saveChanges(ChangesetType changesetType,
                             @Nullable CommonUser user,
                             ChangeCollector collector) throws ProjectException {
        List<FileItem> changes = new ArrayList<>();
        try {
            var fromProjectVersion = collector.collect(changes);
            var transformer = getResourceTransformer();
            if (transformer != null) {
                changes = transformer.transformChangedFiles(getFolderPath(), changes);
            }
            var fileData = getFileData();
            fileData.setAuthor(user == null ? null : user.getUserInfo());
            if (fromProjectVersion != null) {
                fileData.setVersion(fromProjectVersion);
            }
            setFileData(store(fileData, changes, changesetType));
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        } finally {
            for (FileItem change : changes) {
                IOUtils.closeQuietly(change.getStream());
            }
        }
    }

    /** Stores the files into the repository of this folder, naming the repository when it fails. */
    private FileData store(FileData folderData,
                           List<FileItem> changes,
                           ChangesetType changesetType) throws RepositoryWriteException {
        try {
            return getRepository().save(folderData, changes, changesetType);
        } catch (IOException e) {
            throw new RepositoryWriteException(getRepository(), e);
        }
    }

    /**
     * Collects the files that are added, modified or deleted in the given folder compared to this one.
     *
     * @return the version of the given folder the files are read from, or {@code null} if there is none
     */
    private @Nullable String findDiffChanges(AProjectFolder from,
                                             List<FileItem> changes) throws IOException, ProjectException {
        String fromProjectVersion = null;

        var fromRepository = from.getRepository();
        var fromFilePath = from.getFolderPath() + ArtefactPathImpl.SEGMENT_DELIMITER;
        List<FileData> fromList;
        if (fromRepository.supports().versions()) {
            if (from.isHistoric()) {
                fromProjectVersion = from.getHistoryVersion();
                fromList = fromRepository.listFiles(fromFilePath, fromProjectVersion);
            } else {
                var fileData = fromRepository.check(from.getFolderPath());
                if (fileData == null) {
                    fromList = List.of();
                } else {
                    fromProjectVersion = fileData.getVersion();
                    fromList = fromRepository.listFiles(fromFilePath, fromProjectVersion);
                }
            }
        } else {
            fromList = fromRepository.list(fromFilePath);
        }

        var toRepository = getRepository();
        var toFilePath = getFolderPath() + ArtefactPathImpl.SEGMENT_DELIMITER;
        List<FileData> toList = isHistoric() ? toRepository.listFiles(toFilePath, getHistoryVersion())
                : toRepository.list(toFilePath);

        // Search added and modified files
        findAddedAndModifiedFiles(from, fromList, fromProjectVersion, toList, changes);
        // Search deleted files
        findDeletedFiles(from, fromList, toList, changes);
        return fromProjectVersion;
    }

    private void findAddedAndModifiedFiles(AProjectFolder from,
                                           List<FileData> fromList,
                                           @Nullable String fromProjectVersion,
                                           List<FileData> toList,
                                           List<FileItem> changes) throws IOException, ProjectException {
        var transformer = getResourceTransformer();
        var toByName = byName(toList);

        for (FileData fromData : fromList) {
            var nameFrom = fromData.getName();
            var nameTo = getFolderPath() + nameFrom.substring(from.getFolderPath().length());

            // A file without an id was modified or added. A file with one is written unless the destination
            // holds the same revision of it.
            var fromUniqueId = fromData.getUniqueId();
            var toData = fromUniqueId == null ? null : toByName.get(nameTo);
            if (fromUniqueId == null || toData == null || !fromUniqueId.equals(toData.getUniqueId())) {
                var data = copyAndChangeName(fromData, nameTo);
                changes.add(new FileItem(data, readContent(from, nameFrom, fromProjectVersion, transformer)));
            }
        }
    }

    private static InputStream readContent(AProjectFolder from,
                                           String nameFrom,
                                           @Nullable String fromProjectVersion,
                                           @Nullable ResourceTransformer transformer)
            throws IOException, ProjectException {
        var fromRepository = from.getRepository();
        if (transformer != null) {
            FileData fileData = fromRepository.supports().versions() ? fromRepository
                    .checkHistory(nameFrom, fromProjectVersion) : fromRepository.check(nameFrom);
            return transformer
                    .transform(new AProjectResource(from.getProject(), fromRepository, found(fileData, nameFrom)));
        }
        FileItem read = fromRepository.supports().versions() ? fromRepository
                .readHistory(nameFrom, fromProjectVersion) : fromRepository.read(nameFrom);
        return found(read, nameFrom).getStream();
    }

    /** The file the repository answered: absent when it does not hold the file, such as one deleted meanwhile. */
    private static <T> T found(@Nullable T file, String name) throws FileNotFoundException {
        if (file == null) {
            throw new FileNotFoundException("File '%s' is not found.".formatted(name));
        }
        return file;
    }

    private void findDeletedFiles(AProjectFolder from,
                                  List<FileData> fromList,
                                  List<FileData> toList,
                                  List<FileItem> changes) {
        var fromByName = byName(fromList);
        for (FileData toData : toList) {
            var nameTo = toData.getName();
            var nameFrom = from.getFolderPath() + nameTo.substring(getFolderPath().length());

            if (!fromByName.containsKey(nameFrom)) {
                // File was deleted
                changes.add(new FileItem(toData, null));
            }
        }
    }

    private FileData copyAndChangeName(FileData data, String newName) {
        // Keep only required fields. The fields uniqueId and name are required. Fields like author, modifiedAt
        // aren't required for file saving, but retrieving that fields can be slow for a big amount of files.
        var copy = new FileData();
        copy.setName(newName);
        copy.setUniqueId(data.getUniqueId());

        return copy;
    }

    /** The files by their names; of the files sharing a name, the first one. */
    private static Map<String, FileData> byName(List<FileData> files) {
        var byName = new HashMap<String, FileData>();
        for (var file : files) {
            byName.putIfAbsent(file.getName(), file);
        }
        return byName;
    }

    private void findChanges(AProjectFolder from, List<FileItem> files) throws ProjectException {
        var transformer = getResourceTransformer();
        var path = getFolderPath();

        for (AProjectArtefact artefact : from.getArtefacts()) {
            if (artefact instanceof AProjectResource resource) {
                InputStream content = transformer != null ? transformer.transform(resource) : resource.getContent();
                files.add(new FileItem(path + "/" + artefact.getInternalPath(), content));
            } else {
                findChanges((AProjectFolder) artefact, files);
            }
        }
    }

    private final Object lock = new Object();

    @Synchronized("lock")
    protected Map<String, AProjectArtefact> getArtefactsInternal() {
        if (artefacts == null) {
            // The requests of a user change the files of a project while others list them
            artefacts = new ConcurrentHashMap<>(createInternalArtefacts());
        }
        return artefacts;
    }

    protected Map<String, AProjectArtefact> createInternalArtefacts() {
        var internalArtefacts = new HashMap<String, AProjectArtefact>();
        Collection<FileData> fileDatas = new ArrayList<>();
        var path = getFolderPath();
        if (!path.isEmpty() && !path.endsWith("/")) {
            path += "/";
        }
        try {
            if (isHistoric()) {
                if (getRepository().supports().folders()) {
                    var fileData = getFileData();
                    if (fileData != null) {
                        fileDatas = getRepository().listFiles(path, fileData.getVersion());
                    }
                } else {
                    throw new UnsupportedOperationException(
                            "Cannot get internal artifacts for historic project version");
                }
            } else {
                fileDatas = getRepository().list(path);
            }
            for (FileData fileData : fileDatas) {
                if (!fileData.getName().equals(path) && !fileData.isDeleted()) {
                    var artefactName = fileData.getName().substring(path.length());
                    internalArtefacts.put(artefactName, new AProjectResource(getProject(), getRepository(), fileData));
                }
            }
        } catch (IOException ex) {
            log.error(ex.getMessage(), ex);
        }
        return internalArtefacts;
    }

    @Override
    public void refresh() {
        super.refresh();
        synchronized (lock) {
            artefacts = null;
        }
    }

    public void setResourceTransformer(ResourceTransformer resourceTransformer) {
        this.resourceTransformer = resourceTransformer;

        if (artefacts != null) {
            for (AProjectArtefact artefact : artefacts.values()) {
                if (artefact instanceof AProjectFolder folder) {
                    folder.setResourceTransformer(resourceTransformer);
                } else if (artefact instanceof AProjectResource resource) {
                    resource.setResourceTransformer(resourceTransformer);
                }
            }
        }
    }

    public String getRealPath() {
        var path = getFolderPath();
        var repository = getRepository();
        if (repository.supports().mappedFolders()) {
            final var fileData = getFileData();
            if (fileData != null) {
                var mappingData = fileData.getAdditionalData(FileMappingData.class);

                if (mappingData != null && path.equals(mappingData.getExternalPath())) {
                    return mappingData.getInternalPath();
                }
            }

            return ((FolderMapper) repository).getRealPath(path);
        }
        return path;
    }

    @Override
    public boolean isHistoric() {
        return historyVersion != null && isRepositoryVersionable();
    }

    protected boolean isRepositoryVersionable() {
        return getRepository().supports().versions();
    }

    @Override
    public void setFileData(FileData fileData) {
        setFileData(fileData, true);
    }

    /**
     * Associates repository data with this folder.
     *
     * <p>Callers that publish current repository listings can defer version metadata. The metadata is resolved when
     * the project version is requested.
     */
    protected final void setFileData(FileData fileData, boolean resolveHistoryVersion) {
        super.setFileData(fileData);
        if (fileData != null) {
            setFolderPath(fileData.getName());
            if (resolveHistoryVersion) {
                setHistoryVersion(fileData.getVersion());
            }
        }
    }

    @Override
    public ArtefactPathImpl getArtefactPath() {
        return new ArtefactPathImpl(getFolderPath());
    }

    @Override
    public String getInternalPath() {
        var projectPath = getProject().getFileData().getName();
        return folderPath.startsWith(projectPath + "/") ? folderPath.substring(projectPath.length() + 1) : folderPath;
    }

    @Override
    public void delete() throws ProjectException {
        for (AProjectArtefact artefact : getArtefacts()) {
            artefact.delete();
        }
        refresh();
    }

    /** Every file under the folder, however deep. A folder holding no file adds none. */
    public List<AProjectArtefact> filesUnder() {
        var files = new ArrayList<AProjectArtefact>();
        var queue = new ArrayDeque<AProjectFolder>();
        queue.add(this);
        while (!queue.isEmpty()) {
            for (AProjectArtefact artefact : queue.poll().getArtefacts()) {
                if (artefact.isFolder()) {
                    queue.add((AProjectFolder) artefact);
                } else {
                    files.add(artefact);
                }
            }
        }
        return files;
    }
}
