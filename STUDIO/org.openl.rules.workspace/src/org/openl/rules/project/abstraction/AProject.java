package org.openl.rules.project.abstraction;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.common.CommonUser;
import org.openl.rules.common.ProjectException;
import org.openl.rules.common.ProjectVersion;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RepositoryDelegate;
import org.openl.rules.repository.file.FileSystemRepository;
import org.openl.rules.repository.folder.FileChangesFromZip;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;

@Slf4j
public class AProject extends AProjectFolder implements IProject {

    /**
     * true if the project has a folder structure and false if the project is stored as a zip
     */
    private Boolean folderStructure;
    protected List<FileData> historyFileDatas;
    private String lastHistoryVersion;
    private volatile boolean historyVersionResolved = true;
    /**
     * The last answer of {@link #isLastVersion()} for two different revisions. It is immutable, so a reader sees it
     * whole; a race only makes two readers ask the repository.
     */
    private @Nullable Held held;

    public AProject(Repository repository, String folderPath) {
        this(repository, folderPath, null);
    }

    public AProject(Repository repository, String folderPath, String historyVersion) {
        super(null, repository, folderPath, historyVersion);
    }

    public AProject(Repository repository, FileData fileData) {
        super(null, repository, Objects.requireNonNull(fileData, "fileData cannot be null").getName(), null);
        historyVersionResolved = false;
        setFileData(fileData, false);
    }

    @Override
    public String getHistoryVersion() {
        if (!historyVersionResolved) {
            resolveHistoryVersion();
        }
        return super.getHistoryVersion();
    }

    private synchronized void resolveHistoryVersion() {
        if (historyVersionResolved) {
            return;
        }
        var fileData = super.getFileData();
        super.setHistoryVersion(fileData == null ? null : fileData.getVersion());
        historyVersionResolved = true;
    }

    @Override
    public void setHistoryVersion(String historyVersion) {
        super.setHistoryVersion(historyVersion);
        historyVersionResolved = true;
    }

    @Override
    public boolean isHistoric() {
        return getHistoryVersion() != null && isRepositoryVersionable();
    }

    @Override
    public FileData getFileData() {
        var fileData = super.getFileData();
        if (fileData == null) {
            var repository = getRepository();
            // Unwrap delegate repository to get real repository, because delegate repository can be secured.
            // Get file data can't be secured, because it's used in security check to build identity.
            while (repository instanceof RepositoryDelegate delegate) {
                repository = delegate.getOriginal();
            }
            if (isRepositoryVersionable()) {
                fileData = getFileDataForVersionableRepo(repository);
            } else {
                fileData = getFileDataForUnversionableRepo(repository);
            }
            setFileData(fileData);
        }
        return fileData;
    }

    private FileData getFileDataForVersionableRepo(Repository repository) {
        FileData fileData;// In the case of FolderRepository we can retrieve FileData using check()/checkHistory() for a
        // folder.
        try {
            if (!isHistoric() || isLatestRevision()) {
                fileData = repository.check(getFolderPath());
                if (fileData == null) {
                    // A project or deploy configuration doesn't exist yet. Probably we are creating it now.
                    fileData = new FileData();
                    fileData.setName(getFolderPath());
                }
            } else {
                fileData = repository.checkHistory(getFolderPath(), getHistoryVersion());
            }
            if (fileData != null && repository.supports().branches()) {
                fileData.setBranch(((BranchRepository) repository).getBranch());
            }
        } catch (IOException ex) {
            throw new IllegalStateException(ex.getMessage(), ex);
        }
        return fileData;
    }

    protected FileData getFileDataForUnversionableRepo(Repository repository) {
        try {
            var fileData = repository.check(getFolderPath());
            if (fileData == null) {
                // A project doesn't exist yet. Probably we are creating it now.
                fileData = new FileData();
                fileData.setName(getFolderPath());
                fileData.setVersion(getHistoryVersion());
            }
            return fileData;
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    public String getLastHistoryVersion() {
        if (lastHistoryVersion == null) {
            // Retrieving all history is expensive. If it's retrieved already, use it, otherwise detect last version
            // from the repository directly.
            List<FileData> fileDatas = historyFileDatas;
            if (fileDatas != null) {
                lastHistoryVersion = fileDatas.isEmpty() ? null : fileDatas.getLast().getVersion();
            } else {
                lastHistoryVersion = findLastHistoryVersion();
            }
        }
        return lastHistoryVersion;
    }

    protected String findLastHistoryVersion() {
        var folderPath = getFolderPath();
        if (folderPath != null && isRepositoryVersionable()) {
            try {
                var fileData = getRepository().check(folderPath);
                if (fileData != null) {
                    return fileData.getVersion();
                }
            } catch (IOException e) {
                log.error(e.getMessage(), e);
            }
        }
        return null;
    }

    protected final void setLastHistoryVersion(String lastHistoryVersion) {
        this.lastHistoryVersion = lastHistoryVersion;
    }

    /**
     * Whether the project stands on its latest revision.
     *
     * <p>Another revision counts as the latest one when it holds the project alike, as an older head of a Git branch
     * that only other projects changed since: the project stays current until a commit changes its folder, the ignored
     * files of the folder included. The answer is kept for the two revisions it compared until the file data changes.
     */
    public boolean isLastVersion() {
        var historyVersion = getHistoryVersion();
        return historyVersion == null || isLatestRevision() || isHeldAsLast(historyVersion, getLastHistoryVersion());
    }

    /**
     * Whether the project stands on the latest revision itself. An older revision that holds the project alike is
     * another one: it has a version, an author and a date of its own.
     */
    private boolean isLatestRevision() {
        var lastVersion = getLastHistoryVersion();
        return lastVersion == null || lastVersion.equals(getHistoryVersion());
    }

    private boolean isHeldAsLast(String version, String lastVersion) {
        var known = held;
        if (known != null && known.version().equals(version) && known.lastVersion().equals(lastVersion)) {
            return known.held();
        }
        var answer = holdsLastVersion(version);
        held = new Held(version, lastVersion, answer);
        return answer;
    }

    /** Whether the revision holds the project as the latest revision does, as it was told last. */
    private record Held(String version, String lastVersion, boolean held) {
    }

    /**
     * Whether the revision holds the project as its latest revision does, told by the unique ids the repository gives
     * the folder of the project; {@code false} when it gives none.
     */
    protected boolean holdsLastVersion(String version) {
        return isRepositoryVersionable() && holdsLastVersion(getRepository(), getFolderPath(), version);
    }

    protected static boolean holdsLastVersion(Repository repository, @Nullable String folder, String version) {
        if (folder == null) {
            return false;
        }
        try {
            var last = repository.check(folder);
            var lastId = last == null ? null : last.getUniqueId();
            if (lastId == null) {
                return false;
            }
            var revision = repository.checkHistory(folder, version);
            return revision != null && lastId.equals(revision.getUniqueId());
        } catch (IOException e) {
            log.warn("Cannot compare the revision '{}' of '{}' with the latest one.", version, folder, e);
            return false;
        }
    }

    public List<ProjectVersion> getVersions() {
        return getHistoryFileDatas().stream()
                .map(this::createProjectVersion)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * The id the project is addressed by: its repository and the folder it is stored in, hashed.
     *
     * <p>A project opened in the workspace has the id of its folder in the design repository, and a local project the
     * id of its workspace folder.
     *
     * @see ProjectIds
     */
    public ProjectId getProjectId() {
        return ProjectIds.of(getRepository().getId(), getRealPath());
    }

    public String getBusinessName() {
        var folderPath = getFolderPath();
        var repository = getRepository();
        if (repository.supports().mappedFolders()) {
            folderPath = ((FolderMapper) repository).getBusinessName(folderPath);
        }
        return folderPath.substring(folderPath.lastIndexOf('/') + 1);
    }

    public List<FileData> getHistoryFileDatas() {
        if (historyFileDatas == null) {
            try {
                var folderPath = getFolderPath();
                if (folderPath != null && isRepositoryVersionable()) {
                    historyFileDatas = getRepository().listHistory(folderPath);
                } else {
                    // File repository does not have versions
                    historyFileDatas = List.of();
                }
            } catch (IOException ex) {
                log.error(ex.getMessage(), ex);
                return List.of();
            }
        }
        return historyFileDatas;
    }

    @Override
    public void setFileData(FileData fileData) {
        super.setFileData(fileData);
        historyVersionResolved = true;
        historyFileDatas = null;
        lastHistoryVersion = null;
        held = null;
    }

    @Override
    public AProject getProject() {
        return this;
    }

    @Override
    public void delete() throws ProjectException {
        unlock();
        close(null);
        var fileData = getFileData();
        try {
            getRepository().delete(fileData);
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        }
        setFileData(null);
        setHistoryVersion(null); // In some repository types new version is created, so we must change version to latest
    }

    public void delete(CommonUser user, String comment) throws ProjectException {
        if (isDeleted()) {
            throw new ProjectException("Project ''{0}'' is already deleted.", null, getBusinessName());
        }

        unlock();
        close(user);
        var fileData = getFileData();

        var data = new FileData();
        data.setName(fileData.getName());
        data.setVersion(fileData.getVersion());
        data.setAuthor(user.getUserInfo());
        data.setComment(comment);
        try {
            getRepository().delete(data);
        } catch (IOException e) {
            throw new RepositoryWriteException(getRepository(), e);
        }
        setFileData(null);
        setHistoryVersion(null); // In some repository types new version is created, so we must change version to latest
    }

    /**
     * Closes the project for the user.
     *
     * @param user the user who closes the project
     * @throws ProjectException if a project cannot release what it holds for the user
     */
    // A hook: RulesProject overrides it and unlocks the project the user has locked.
    @SuppressWarnings("java:S1172")
    public void close(CommonUser user) throws ProjectException {
        refresh();
    }

    @Override
    public boolean isDeleted() {
        try {
            var fileData = getFileData();
            return fileData == null || fileData.isDeleted();
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            return false;
        }
    }

    @Override
    protected Map<String, AProjectArtefact> createInternalArtefacts() {
        if (isFolder()) {
            return super.createInternalArtefacts();
        }

        final var internalArtefacts = new HashMap<String, AProjectArtefact>();

        final var folderPath = getFolderPath();
        final var repository = getRepository();
        FileItem fileItem = null;
        String version = null;
        try {
            if (isHistoric()) {
                var fileData = getFileData();
                if (fileData != null) {
                    version = fileData.getVersion();
                    fileItem = repository.readHistory(folderPath, version);
                }
            } else {
                fileItem = repository.read(folderPath);
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException(ex);
        }
        if (fileItem == null) {
            return internalArtefacts;
        }
        var zipFolderRepository = new ZipFolderRepository(repository, folderPath, version);
        try (var stream = fileItem.getStream(); var zipInputStream = new ZipInputStream(stream)) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                var fileData = new FileData();
                final var artefactName = entry.getName();
                fileData.setName(folderPath + "/" + artefactName);
                var resource = new AProjectResource(getProject(), zipFolderRepository, fileData);
                internalArtefacts.put(artefactName, resource);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }

        return internalArtefacts;
    }

    public boolean isOpenedForEditing() {
        // A project outside a user workspace is never opened for editing.
        return false;
    }

    @Override
    public void update(AProjectArtefact newFolder, CommonUser user) throws ProjectException {
        if (!(newFolder instanceof AProject projectFrom)) {
            throw new IllegalArgumentException("Cannot update not from AProject");
        }

        var repositoryTo = getRepository();

        if (isFolder()) {
            if (projectFrom.isFolder()) {
                super.update(projectFrom, user);
            } else {
                setFileData(unpack(projectFrom, repositoryTo, getFolderPath(), user));
            }
        } else {
            if (!projectFrom.isFolder()) {
                if (getResourceTransformer() != null) {
                    // projectFrom will be unarchived, transformed and then archived
                    unpackTransformAndArchive(projectFrom, user);
                } else {
                    // Just copy a single file
                    copyArchive(projectFrom, repositoryTo, user);
                }
            } else {
                transformAndArchive(projectFrom, user);
            }
        }
    }

    private void unpackTransformAndArchive(AProject projectFrom, @Nullable CommonUser user) throws ProjectException {
        Path tempFolder = null;
        try {
            // Unpack to temp folder
            tempFolder = FileTool.createTempDirectory("openl");
            try (var tempRepository = new FileSystemRepository()) {
                tempRepository.setRoot(tempFolder);
                tempRepository.initialize();
                unpack(projectFrom, tempRepository, projectFrom.getBusinessName(), user);
                var tempProject = new AProject(tempRepository, projectFrom.getBusinessName());

                transformAndArchive(tempProject, user);
            }
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        } finally {
            FileUtils.deleteQuietly(tempFolder);
        }
    }

    private void copyArchive(AProject projectFrom,
                             Repository repositoryTo,
                             @Nullable CommonUser user) throws ProjectException {
        var fileData = getFileData();
        try {
            var fileItem = readArchive(projectFrom);
            if (fileItem == null) {
                throw new ProjectException("The archive of the project ''{0}'' is not found.",
                        null,
                        projectFrom.getFolderPath());
            }
            try (var stream = fileItem.getStream()) {
                fileData.setSize(fileItem.getData().getSize());
                fileData.setAuthor(user == null ? null : user.getUserInfo());
                setFileData(store(repositoryTo, fileData, stream));
            }
        } catch (IOException ex) {
            throw new ProjectException(ex.getMessage(), ex);
        }
    }

    /**
     * Archives the files of the folder project into this one. The archive is written to a temporary file, not kept in
     * memory. The content of every file is closed whatever happens.
     */
    private void transformAndArchive(AProject projectFrom, CommonUser user) throws ProjectException {
        var fileData = getFileData();
        List<FileItem> changes = new ArrayList<>();
        Path archive = null;
        try {
            for (AProjectArtefact artefact : projectFrom.getArtefacts()) {
                writeArtefact(changes, artefact);
            }

            if (getResourceTransformer() != null) {
                changes = getResourceTransformer().transformChangedFiles(null, changes);
            }

            archive = FileTool.createTempFile("openl-project", ".zip");
            try (var zipOutputStream = new ZipOutputStream(Files.newOutputStream(archive))) {
                for (FileItem file : changes) {
                    zipOutputStream.putNextEntry(new ZipEntry(file.getData().getName()));

                    try (var content = file.getStream()) {
                        content.transferTo(zipOutputStream);
                        zipOutputStream.closeEntry();
                    }
                }
                zipOutputStream.finish();
            }

            fileData.setAuthor(user == null ? null : user.getUserInfo());
            fileData.setSize(Files.size(archive));
            try (var content = Files.newInputStream(archive)) {
                setFileData(store(getRepository(), fileData, content));
            }
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        } finally {
            changes.forEach(change -> IOUtils.closeQuietly(change.getStream()));
            FileUtils.deleteQuietly(archive);
        }
    }

    /** Reads the archive of a project, of its version when the project is historic, or {@code null} when absent. */
    private static @Nullable FileItem readArchive(AProject project) throws IOException {
        var repository = project.getRepository();
        return project.isHistoric()
                ? repository.readHistory(project.getFolderPath(), project.getFileData().getVersion())
                : repository.read(project.getFolderPath());
    }

    /** Stores the archive of the project into the repository, naming the repository when it fails. */
    private static FileData store(Repository repository,
                                  FileData fileData,
                                  InputStream archive) throws RepositoryWriteException {
        try {
            return repository.save(fileData, archive);
        } catch (IOException e) {
            throw new RepositoryWriteException(repository, e);
        }
    }

    private FileData unpack(AProject projectFrom,
                            Repository repositoryTo,
                            String folderTo,
                            CommonUser user) throws ProjectException {
        try {
            var fileItem = readArchive(projectFrom);
            if (fileItem == null) {
                return getFileData();
            }
            try (var stream = new ZipInputStream(fileItem.getStream())) {
                var fileData = getFileData();
                fileData.setAuthor(user == null ? null : user.getUserInfo());
                return repositoryTo
                        .save(fileData, new FileChangesFromZip(stream, folderTo), ChangesetType.FULL);
            }
        } catch (IOException | UncheckedIOException e) {
            throw new ProjectException(e.getMessage(), e);
        }
    }

    private void writeArtefact(List<FileItem> files, AProjectArtefact artefact) throws IOException,
            ProjectException {
        if (artefact instanceof AProjectResource resource) {
            InputStream content = getResourceTransformer() != null ? getResourceTransformer().transform(resource) : resource.getContent();
            files.add(new FileItem(resource.getInternalPath(), content));
        } else {
            var folder = (AProjectFolder) artefact;
            for (AProjectArtefact a : folder.getArtefacts()) {
                writeArtefact(files, a);
            }
        }
    }

    @Override
    public boolean isFolder() {
        return folderStructure != null ? folderStructure : getRepository().supports().folders();
    }

    /**
     * Override folder structure. For example FileSystemRepository by default contains projects as folders. But
     * sometimes it can contain projects as zips (See an example in FileSystemDataSource).
     */
    void overrideFolderStructure(Boolean folderStructure) {
        this.folderStructure = folderStructure;
    }

    @Override
    public String getInternalPath() {
        // The root of the project
        return "";
    }
}
