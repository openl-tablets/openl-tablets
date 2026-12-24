package org.openl.rules.workspace.dtr.impl;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Locked;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.AdditionalData;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.ConflictResolveData;
import org.openl.rules.repository.api.Features;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.MergeOutcome;
import org.openl.rules.repository.api.MergeScope;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RevisionChanges;
import org.openl.rules.repository.api.SearchableRepository;
import org.openl.rules.repository.api.UnmergedChanges;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.rules.workspace.dtr.ProjectsChangedOutside;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.HashingUtils;
import org.openl.util.IOUtils;
import org.openl.util.StringUtils;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
@Slf4j
public final class MappedRepository implements BranchRepository, Closeable, FolderMapper {
    private static final String SEPARATOR = ":";
    private static final int TREE_REVISION_CACHE_CAPACITY = 2_048;
    private static final int DESCRIPTOR_REVISION_CACHE_CAPACITY = 65_536;
    private static final int FOLDER_HASH_CACHE_CAPACITY = 4_096;

    @Getter
    @Setter
    private Repository delegate;

    final AtomicReference<ProjectIndexCache> indexCache = new AtomicReference<>();
    /*
     * The locks are taken in this order: rebuildLock, then the locks of the delegate, then indexLock. indexLock is
     * never held while the delegate is called: a save holds the lock of the delegate while it checks its files
     * against the index, so a thread holding indexLock while it waits for the delegate would deadlock with it.
     */
    private final ReadWriteLock indexLock = new ReentrantReadWriteLock();
    /** Lets one thread at a time rebuild the index, so a rebuild never publishes an index older than the last one. */
    private final Lock rebuildLock = new ReentrantLock();
    /** The folders being saved under a new mapping. A rebuild keeps their mapping, which its scan may not find yet. */
    private final Set<FileData> foldersBeingMapped = ConcurrentHashMap.newKeySet();
    /** The number of scans of the repository started so far. */
    private final AtomicLong scansStarted = new AtomicLong();
    /**
     * The paths written through this repository, which may add a project. A scan started after the last write of a
     * path is done forgets it.
     */
    private final Map<String, OwnChange> ownSaves = new ConcurrentHashMap<>();
    /**
     * The paths deleted through this repository, which may remove a project. A scan started after the last deletion
     * of a path is done forgets it.
     */
    private final Map<String, OwnChange> ownDeletions = new ConcurrentHashMap<>();
    /** The projects by folder the last scan found, or {@code null} before the first one. Guarded by rebuildLock. */
    private @Nullable Map<String, String> lastScan;
    /**
     * Told of the projects a scan finds added or removed outside OpenL Studio, given when the repository is created. A
     * repository without it, such as a view of another branch, keeps no track of them. Closing the repository stops
     * telling.
     */
    private final AtomicReference<@Nullable Consumer<ProjectsChangedOutside>> outsideChangesListener =
            new AtomicReference<>();
    private BoundedCache<String, ProjectIndex> indexesByTreeRevision =
            new BoundedCache<>(TREE_REVISION_CACHE_CAPACITY);
    private BoundedCache<String, String> projectNamesByDescriptorRevision =
            new BoundedCache<>(DESCRIPTOR_REVISION_CACHE_CAPACITY);
    private Map<String, String> hashesByPath = new ConcurrentHashMap<>();

    @Setter(AccessLevel.PRIVATE)
    private String baseFolder;

    @Setter(AccessLevel.PRIVATE)
    private boolean includeExcelFilesInProjectDiscovery;

    public static Repository create(Repository delegate, String baseFolder) {
        return create(delegate, baseFolder, false);
    }

    static MappedRepository create(Repository delegate,
                                   String baseFolder,
                                   boolean includeExcelFilesInProjectDiscovery) {
        return create(delegate, baseFolder, includeExcelFilesInProjectDiscovery, null);
    }

    /**
     * Creates the repository and builds its first mapping.
     *
     * @param outsideChangesListener told of the projects later scans find added or removed outside OpenL Studio, or
     *                               {@code null} to keep no track of them
     */
    static MappedRepository create(Repository delegate,
                                   String baseFolder,
                                   boolean includeExcelFilesInProjectDiscovery,
                                   @Nullable Consumer<ProjectsChangedOutside> outsideChangesListener) {
        MappedRepository mappedRepository = null;
        try {
            mappedRepository = new MappedRepository();
            mappedRepository.setDelegate(delegate);
            mappedRepository.setBaseFolder(baseFolder);
            mappedRepository.setIncludeExcelFilesInProjectDiscovery(includeExcelFilesInProjectDiscovery);
            // Before the first scan, which the scans after it are compared with
            mappedRepository.outsideChangesListener.set(outsideChangesListener);
            mappedRepository.buildFirstMapping();
        } catch (Exception e) {
            // If exception is thrown, we must close repository in this method and rethrow exception.
            // If no exception, repository will be closed later.
            if (mappedRepository != null) {
                IOUtils.closeQuietly(mappedRepository);
            }
            throw e;
        }
        return mappedRepository;
    }

    @Override
    public void close() throws IOException {
        outsideChangesListener.set(null);
        indexLock.writeLock().lock();
        try {
            indexCache.set(new ProjectIndexCache(new ProjectIndex()));
        } finally {
            indexLock.writeLock().unlock();
        }

        if (delegate instanceof Closeable closeable) {
            closeable.close();
        } else if (delegate != null) {
            try {
                delegate.close();
            } catch (Exception e) {
                throw new IOException(e);
            }
        }
    }

    @Override
    public String getId() {
        return delegate.getId();
    }

    @Override
    public String getName() {
        return delegate.getName();
    }

    @Override
    public List<FileData> list(String path) throws IOException {
        var mapping = getUpToDateMapping();

        var internal = new ArrayList<FileData>();
        for (ProjectInfo project : mapping.getProjects()) {
            var external = baseFolder + getMappedName(project);
            if (external.startsWith(path)) {
                internal.addAll(delegate.list(project.getPath() + "/"));
            } else if (path.startsWith(external + "/")) {
                internal.addAll(delegate.list(toInternal(mapping, path)));
            }
        }

        return toExternal(mapping, internal);
    }

    @Override
    public FileData check(String name) throws IOException {
        var mapping = getUpToDateMapping();
        var check = delegate.check(toInternal(mapping, name));
        return toExternal(mapping, check);
    }

    @Override
    public FileItem read(String name) throws IOException {
        var mapping = getUpToDateMapping();
        return toExternal(mapping, delegate.read(toInternal(mapping, name)));
    }

    @Override
    public FileData save(FileData data, InputStream stream) throws IOException {
        var mapping = getUpToDateMapping();
        var internal = toInternal(mapping, data);
        return ownChange(ownSaves,
                mapping,
                List.of(internal),
                current -> toExternal(current, delegate.save(internal, stream)));
    }

    @Override
    public List<FileData> save(List<FileItem> fileItems) throws IOException {
        var mapping = getUpToDateMapping();
        var fileItemsInternal = fileItems.stream()
                .map(fi -> new FileItem(toInternal(mapping, fi.getData()), fi.getStream()))
                .toList();
        var paths = fileItemsInternal.stream().map(FileItem::getData).toList();
        return ownChange(ownSaves, mapping, paths, current -> toExternal(current, delegate.save(fileItemsInternal)));
    }

    @Override
    public boolean delete(FileData data) throws IOException {
        var mapping = getUpToDateMapping();
        var internal = toInternal(mapping, data);
        return ownChange(ownDeletions, mapping, List.of(internal), current -> {
            var deleted = delegate.delete(internal);
            if (deleted) {
                removeMapping(data.getName());
            }
            return deleted;
        });
    }

    /**
     * Makes a change through this repository with the mapping given, noting its paths among the changes given. A scan
     * during the change, or before the next scan starts, tells no project of those paths as added outside when the
     * change writes them, or as removed outside when it deletes them, whether the change succeeds or not.
     */
    private <T> T ownChange(Map<String, OwnChange> changes,
                            ProjectIndex mapping,
                            List<FileData> paths,
                            MappedCall<T> change) throws IOException {
        if (outsideChangesListener.get() == null) {
            return change.apply(mapping);
        }
        var names = paths.stream().map(FileData::getName).map(MappedRepository::withoutSlash).toList();
        names.forEach(name -> changes.merge(name, new OwnChange(1, 0), OwnChange::plus));
        try {
            return change.apply(mapping);
        } finally {
            var done = new OwnChange(-1, scansStarted.get());
            names.forEach(name -> changes.merge(name, done, OwnChange::plus));
        }
    }

    private static String withoutSlash(String path) {
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    /**
     * The changes of a path made through this repository.
     *
     * @param running the number of the changes being made
     * @param done    the number of the scans started when the last change ended
     */
    private record OwnChange(int running, long done) {

        OwnChange plus(OwnChange other) {
            return new OwnChange(running + other.running, Math.max(done, other.done));
        }

        /** Whether a scan forgets the changes: none is being made, and the last one ended before the scan started. */
        boolean forgottenBy(long scan) {
            return running == 0 && done < scan;
        }
    }

    @Override
    public boolean delete(List<FileData> data) throws IOException {
        throw new UnsupportedOperationException();
    }

    @Override
    public void setListener(final Listener callback) {
        if (callback == null) {
            // Removing the listener must actually stop the monitor; wrapping null would restart it and trigger a fetch.
            // As a result, application cannot correctly release all resources at shutdown
            delegate.setListener(null);
        } else {
            delegate.setListener(() -> {
                try {
                    rebuildIndex();
                } catch (Exception e) {
                    log.warn(e.getMessage(), e);
                }

                callback.onChange();
            });
        }
    }

    @Override
    public List<FileData> listHistory(String name) throws IOException {
        var mapping = getUpToDateMapping();
        return toExternal(mapping, delegate.listHistory(toInternal(mapping, name)));
    }

    @Override
    public List<FileData> listHistory(String name,
                                      String globalFilter,
                                      boolean techRevs,
                                      Pageable pageable) throws IOException {
        var mapping = getUpToDateMapping();
        return toExternal(mapping,
                ((SearchableRepository) delegate)
                        .listHistory(toInternal(mapping, name), globalFilter, techRevs, pageable));
    }

    @Override
    public FileData checkHistory(String name, String version) throws IOException {
        var mapping = getUpToDateMapping();
        return toExternal(mapping, delegate.checkHistory(toInternal(mapping, name), version));
    }

    @Override
    public FileItem readHistory(String name, String version) throws IOException {
        var mapping = getUpToDateMapping();
        return toExternal(mapping, delegate.readHistory(toInternal(mapping, name), version));
    }

    @Override
    public boolean deleteHistory(FileData data) throws IOException {
        return data.getVersion() == null && delete(data);
    }

    @Override
    public FileData copyHistory(String srcName, FileData destData, String version) throws IOException {
        return withFolderMapping(destData, mapping -> toExternal(mapping,
                delegate.copyHistory(toInternal(mapping, srcName), toInternal(mapping, destData), version)));
    }

    /**
     * Lists the projects the mapping places directly in the folder.
     *
     * <p>A project folder the mapping names and the repository no longer has was moved or deleted outside OpenL
     * Studio since the mapping was built, and a folder the change created is not mapped yet. The mapping is rebuilt
     * then, so the listing shows the projects as the repository holds them. A folder being saved under a new mapping
     * is not written yet, and is no sign of such a change.
     */
    @Override
    public List<FileData> listFolders(String path) throws IOException {
        var mapping = getUpToDateMapping();
        var listing = mappedFolders(mapping, path);
        if (!listing.complete()) {
            rebuildIndex();
            mapping = getUpToDateMapping();
            listing = mappedFolders(mapping, path);
        }
        return toExternal(mapping, listing.folders());
    }

    /**
     * The project folders the mapping places directly in the folder, and whether the repository has every one of them
     * but the folders being saved.
     */
    private MappedFolders mappedFolders(ProjectIndex mapping, String path) throws IOException {
        var internal = new ArrayList<FileData>();
        var complete = true;
        for (ProjectInfo project : mapping.getProjects()) {
            var external = baseFolder + getMappedName(project);
            if (external.startsWith(path) && !external.substring(path.length()).contains("/")) {
                // "external" is direct child of "path"
                var data = delegate.check(project.getPath());
                if (data == null) {
                    log.debug("Project {} is not found.", project.getPath());
                    complete &= isBeingMapped(project);
                } else {
                    internal.add(data);
                }
            }
        }
        return new MappedFolders(internal, complete);
    }

    private boolean isBeingMapped(ProjectInfo project) {
        return foldersBeingMapped.stream()
                .map(folder -> folder.getAdditionalData(FileMappingData.class))
                .anyMatch(mapping -> mapping != null && project.getPath().equals(mapping.getInternalPath()));
    }

    private record MappedFolders(List<FileData> folders, boolean complete) {
    }

    @Override
    public List<FileData> listFiles(String path, String version) throws IOException {
        var mapping = getUpToDateMapping();
        return toExternal(mapping, delegate.listFiles(toInternal(mapping, path), version));
    }

    @Override
    public FileData save(FileData folderData,
                         Iterable<FileItem> files,
                         ChangesetType changesetType) throws IOException {
        return withFolderMapping(folderData, mapping -> toExternal(mapping,
                delegate.save(toInternal(mapping, folderData), toInternal(mapping, folderData, files), changesetType)));
    }

    /**
     * Calls the delegate with the mapping of the folder the data is written to.
     *
     * <p>A folder written under a new mapping is mapped before the call. A rebuild keeps that mapping until the call
     * ends: its scan may not find the folder until the delegate has written it.
     */
    private <T> T withFolderMapping(FileData folderData, MappedCall<T> call) throws IOException {
        if (!isUpdateConfigNeeded(folderData)) {
            var mapping = getUpToDateMapping();
            return ownChange(ownSaves, mapping, List.of(toInternal(mapping, folderData)), call);
        }
        foldersBeingMapped.add(folderData);
        try {
            var mapping = updateConfigFile(folderData);
            return ownChange(ownSaves, mapping, List.of(toInternal(mapping, folderData)), call);
        } finally {
            stopKeepingMapping(folderData);
        }
    }

    /**
     * Lets a rebuild drop the mapping of the folder, which the delegate has written or failed to write. A rebuild
     * that scanned the repository before the write scans it again.
     */
    @Locked.Write("indexLock")
    private void stopKeepingMapping(FileData folderData) {
        foldersBeingMapped.remove(folderData);
        var cache = indexCache.get();
        indexCache.set(new ProjectIndexCache(cache.index(), cache.lastUpdateTime()));
    }

    /** A call of the delegate, whose paths are translated with the given mapping. */
    @FunctionalInterface
    private interface MappedCall<T> {
        T apply(ProjectIndex mapping) throws IOException;
    }

    @Override
    public Features supports() {
        var features = delegate.supports();
        return new FeaturesBuilder(delegate)
                .setVersions(features.versions())
                .setMappedFolders(true)
                .setBranches(features.branches())
                .setFolders(features.folders())
                .setSupportsUniqueFileId(features.uniqueFileId())
                .setSearchable(features.searchable())
                .setComments(features.comments())
                .build();
    }

    @Override
    public MergeOutcome merge(String branchFrom,
                              UserInfo author,
                              ConflictResolveData conflictResolveData) throws IOException {
        // The paths of the outcome are the paths of the repository itself, as the paths of a conflict are.
        return ((BranchRepository) delegate).merge(branchFrom, author, conflictResolveData);
    }

    @Override
    public @Nullable String getBaseBranch() {
        return delegate.supports().branches() ? ((BranchRepository) delegate).getBaseBranch() : null;
    }

    @Override
    public Map<String, BranchStatus> getBranchStatuses(Collection<String> branches) throws IOException {
        return ((BranchRepository) delegate).getBranchStatuses(branches);
    }

    @Override
    public Map<String, BranchTreeRevision> getBranchTreeRevisions(Collection<String> branches,
                                                                  String path) throws IOException {
        var internalPath = path;
        if (!path.isEmpty()) {
            internalPath = toInternal(getUpToDateMapping(), path);
        }
        return ((BranchRepository) delegate).getBranchTreeRevisions(branches, internalPath);
    }

    /**
     * Tells which of the given project paths exist in each commit. Every path is translated to its internal folder
     * by the mapping of the branch this repository serves, so a project is looked for in the same folder in every
     * commit.
     */
    @Override
    public Map<String, Set<String>> getPresentPaths(Collection<String> commits,
                                                    Collection<String> paths) throws IOException {
        var mapping = getUpToDateMapping();
        var externalByInternal = new HashMap<String, List<String>>();
        for (var path : paths) {
            externalByInternal.computeIfAbsent(toInternal(mapping, path), ignored -> new ArrayList<>()).add(path);
        }
        var present = ((BranchRepository) delegate).getPresentPaths(commits, externalByInternal.keySet());
        var result = new HashMap<String, Set<String>>();
        present.forEach((commit, internalPaths) -> result.put(commit,
                internalPaths.stream()
                        .flatMap(internal -> externalByInternal.getOrDefault(internal, List.of()).stream())
                        .collect(Collectors.toSet())));
        return result;
    }

    @Override
    public @NonNull Map<@NonNull String, @NonNull String> getForkPoints(@NonNull Collection<@NonNull String> commits,
                                                                        @NonNull String other) throws IOException {
        return ((BranchRepository) delegate).getForkPoints(commits, other);
    }

    @Override
    public boolean isMergedInto(String from, String to) throws IOException {
        return ((BranchRepository) delegate).isMergedInto(from, to);
    }

    @Override
    public MergeScope getMergeScope(String from, String to) throws IOException {
        return ((BranchRepository) delegate).getMergeScope(from, to);
    }

    /** Returns the real paths of the files in the repository, as {@link #getMergeScope} does. */
    @Override
    public UnmergedChanges getUnmergedChanges(String branch) throws IOException {
        return ((BranchRepository) delegate).getUnmergedChanges(branch);
    }

    /**
     * Tells the changes by the paths the repository really keeps the files under, as {@link #getMergeScope} does: a
     * project the changes deleted no longer has a name of its own here.
     */
    @Override
    public RevisionChanges listChanges(String path, @Nullable String from, String to) throws IOException {
        return ((BranchRepository) delegate).listChanges(path, from, to);
    }

    @Override
    public List<FileData> listNewRevisions(String path,
                                           Collection<String> known,
                                           String revision) throws IOException {
        return ((BranchRepository) delegate).listNewRevisions(path, known, revision);
    }

    @Override
    public @Nullable FileData findCommonRevision(String path, String first, String second) throws IOException {
        return ((BranchRepository) delegate).findCommonRevision(path, first, second);
    }

    @Override
    public Set<String> findConflicts(String path, String first, String second) throws IOException {
        return ((BranchRepository) delegate).findConflicts(path, first, second);
    }

    @Override
    public String getBranch() {
        return ((BranchRepository) delegate).getBranch();
    }

    @Override
    public @Nullable String createRepositoryBranch(String branch, @Nullable String startPoint) throws IOException {
        return ((BranchRepository) delegate).createRepositoryBranch(branch, startPoint);
    }

    @Override
    public void deleteRepositoryBranch(String branch) throws IOException {
        ((BranchRepository) delegate).deleteRepositoryBranch(branch);
    }

    @Override
    public void deleteRepositoryBranch(String branch, String tip) throws IOException {
        ((BranchRepository) delegate).deleteRepositoryBranch(branch, tip);
    }

    @Override
    public List<String> listBranches() throws IOException {
        return ((BranchRepository) delegate).listBranches();
    }

    @Override
    public BranchRepository forBranch(String branch) throws IOException {
        var delegateForBranch = ((BranchRepository) delegate).forBranch(branch);

        var mappedRepository = new MappedRepository();
        mappedRepository.setDelegate(delegateForBranch);
        mappedRepository.setBaseFolder(baseFolder);
        mappedRepository.setIncludeExcelFilesInProjectDiscovery(includeExcelFilesInProjectDiscovery);
        // Share the caches so a lazy refresh can reuse a mapping already built for the same tree.
        mappedRepository.indexesByTreeRevision = indexesByTreeRevision;
        mappedRepository.projectNamesByDescriptorRevision = projectNamesByDescriptorRevision;
        mappedRepository.hashesByPath = hashesByPath;
        // The project mapping is built lazily on first access (see getUpToDateMapping), so selecting a branch
        // stays cheap. Eagerly scanning every branch on startup froze repositories that hold many branches.
        return mappedRepository;
    }

    @Override
    public void addMapping(String internal) throws IOException {
        if (internal.endsWith("/")) {
            internal = internal.substring(0, internal.length() - 1);
        }

        var fullName = internal + "/rules.xml";
        // No descriptor, or one deleted by another program meanwhile, names the project after its folder
        var descriptorItem = delegate.read(fullName);
        ProjectInfo project;
        if (descriptorItem != null) {
            try (var is = descriptorItem.getStream()) {
                project = new ProjectInfo(getProjectName(is, internal), internal);
            }
        } else {
            project = new ProjectInfo(internal.substring(internal.lastIndexOf('/') + 1), internal);
        }
        refreshExpiredMapping();
        indexLock.writeLock().lock();
        try {
            var externalToInternal = currentMappingCopy();
            if (externalToInternal.getProjects()
                    .stream()
                    .anyMatch(p -> p.getName().equals(project.getName()) && p.getPath().equals(project.getPath()))) {
                throw new IOException("Project \"" + project.getName() + "\" with path \"" + project
                        .getPath() + "\" is already imported.");
            }
            externalToInternal.getProjects().add(project);
            indexCache.set(new ProjectIndexCache(externalToInternal));
        } finally {
            indexLock.writeLock().unlock();
        }
    }

    private void removeMapping(String external) {
        refreshExpiredMapping();
        indexLock.writeLock().lock();
        try {
            var externalToInternal = currentMappingCopy();
            Predicate<ProjectInfo> mapped = projectInfo -> external.equals(baseFolder + getMappedName(projectInfo));
            var projects = externalToInternal.getProjects();
            var discardedFolders = projects.stream().filter(mapped).map(ProjectInfo::getPath).toList();
            projects.removeIf(mapped);
            // Last, because naming the projects that stay is what tells them apart, and that names this one too.
            discardedFolders.forEach(hashesByPath::remove);

            indexCache.set(new ProjectIndexCache(externalToInternal));
        } finally {
            indexLock.writeLock().unlock();
        }
    }

    private Optional<ProjectInfo> findProject(ProjectIndex projectIndex, FileData data) {
        var mappingData = data.getAdditionalData(FileMappingData.class);
        if (mappingData != null) {
            var internalPath = mappingData.getInternalPath();
            return projectIndex.getProjects().stream().filter(p -> internalPath.equals(p.getPath())).findFirst();
        }
        String name = data.getName().startsWith(baseFolder) ? data.getName().substring(baseFolder.length())
                : data.getName();
        return projectIndex.getProjects().stream().filter(p -> name.equals(getMappedName(p))).findFirst();
    }


    /**
     * Get the current in-memory index with refresh check.
     * The index is regenerated from the repository every 30 minutes.
     *
     * @return a copy of the current project index
     */
    private ProjectIndex getUpToDateMapping() {
        refreshExpiredMapping();
        // Use read lock for reading the current index
        indexLock.readLock().lock();
        try {
            return currentMappingCopy();
        } finally {
            indexLock.readLock().unlock();
        }
    }

    /** Returns a copy of the index in use. The caller has refreshed the index and holds {@link #indexLock}. */
    private ProjectIndex currentMappingCopy() {
        return indexCache.get().getCopy();
    }

    /**
     * Rebuilds the mapping when there is none yet or when it has expired.
     *
     * <p>The first mapping is waited for. An expired one is rebuilt only when no other thread is rebuilding it, and is
     * served meanwhile: the caller may hold a lock of the delegate that the other rebuild waits for.
     */
    private void refreshExpiredMapping() {
        var cache = indexCache.get();
        if (cache == null) {
            buildFirstMapping();
        } else if (cache.isExpired() && rebuildLock.tryLock()) {
            try {
                // Another thread may have rebuilt it since
                if (indexCache.get().isExpired()) {
                    refreshMapping();
                }
            } finally {
                rebuildLock.unlock();
            }
        }
    }

    /** Builds the first mapping, unless another thread has built it meanwhile. */
    @Locked("rebuildLock")
    private void buildFirstMapping() {
        if (indexCache.get() == null) {
            refreshMapping();
        }
    }

    /** The mapping in use, shared with the caller, which must not change it. */
    private ProjectIndex currentMapping() {
        refreshExpiredMapping();
        return indexCache.get().index();
    }

    private Iterable<FileItem> toInternal(final ProjectIndex mapping,
                                          FileData folderData,
                                          final Iterable<FileItem> files) {
        return () -> new Iterator<>() {
            private final Iterator<FileItem> iterator = files.iterator();

            @Override
            public boolean hasNext() {
                return iterator.hasNext();
            }

            @Override
            public FileItem next() {
                var external = iterator.next();
                var data = external.getData();
                String name;
                if (folderData != null && folderData.getAdditionalData(FileMappingData.class) != null) {
                    var path = data.getName();
                    if (path.startsWith(folderData.getName())) {
                        var folderPath = folderData.getAdditionalData(FileMappingData.class).getInternalPath();
                        path = folderPath + path.substring(folderData.getName().length());
                    }
                    name = path;
                } else {
                    name = toInternalPath(mapping, data);
                }
                // A copy: the files are the caller's, and a repository may read them more than once
                return new FileItem(data.renamed(name), external.getStream());
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("Remove is not supported");
            }
        };
    }

    private FileData toInternal(final ProjectIndex externalToInternal, FileData data) {
        var copy = new FileData();
        copy.setVersion(data.getVersion());
        copy.setAuthor(data.getAuthor());
        copy.setComment(data.getComment());
        copy.setSize(data.getSize());
        copy.setDeleted(data.isDeleted());
        copy.setName(toInternalPath(externalToInternal, data));

        for (AdditionalData<?> value : data.getAdditionalData().values()) {
            copy.addAdditionalData(value.convertPaths(oldPath -> toInternal(externalToInternal, oldPath)));
        }

        return copy;
    }

    private String toInternal(ProjectIndex externalToInternal, String externalPath) {
        if (externalPath == null) {
            return null;
        }
        for (ProjectInfo project : externalToInternal.getProjects()) {
            var externalBase = baseFolder + getMappedName(project);
            if (externalPath.equals(externalBase) || externalPath.startsWith(externalBase + "/")) {
                return project.getPath() + externalPath.substring(externalBase.length());
            }
        }

        // The root of the repository holds the projects, so no project maps it.
        if (!externalPath.isEmpty()) {
            log.warn("Mapping for external folder '{}' is not found. Use it as is.", externalPath);
        }
        return externalPath;
    }

    private String toInternalPath(ProjectIndex externalToInternal, FileData data) {
        var mappingData = data.getAdditionalData(FileMappingData.class);
        if (mappingData != null) {
            return mappingData.getInternalPath();
        }

        return toInternal(externalToInternal, data.getName());
    }

    private List<FileData> toExternal(ProjectIndex externalToInternal, List<FileData> internal) {
        return internal.stream()
                .map(data -> toExternal(externalToInternal, data))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private FileItem toExternal(ProjectIndex externalToInternal, FileItem internal) {
        if (internal == null) {
            return null;
        }
        return new FileItem(toExternal(externalToInternal, internal.getData()), internal.getStream());
    }

    private FileData toExternal(ProjectIndex externalToInternal, FileData data) {
        if (data == null) {
            return null;
        }

        var name = toExternal(externalToInternal, data.getName());
        data.addAdditionalData(new FileMappingData(name, data.getName()));
        data.setName(name);

        return data;
    }

    private String toExternal(ProjectIndex externalToInternal, String internalPath) {
        for (ProjectInfo project : externalToInternal.getProjects()) {
            var internalBase = project.getPath();
            if (internalBase.endsWith("/")) {
                internalBase = internalBase.substring(0, internalBase.length() - 1);
            }
            if (internalPath.equals(internalBase) || internalPath.startsWith(internalBase + "/")) {
                return baseFolder + getMappedName(project) + internalPath.substring(internalBase.length());
            }
        }

        // The root of the repository holds the projects, so no project maps it. Any other folder shouldn't occur: if it
        // occurred, it's a bug.
        if (!internalPath.isEmpty()) {
            log.warn("Mapping for internal folder '{}' is not found. Use it as is.", internalPath);
        }
        return internalPath;
    }

    @Override
    public void validateConnection() throws IOException {
        delegate.validateConnection();
    }

    @Override
    public void validateWriteAccess() throws IOException {
        delegate.validateWriteAccess();
    }

    /**
     * Generate project index by scanning the repository.
     * The index is maintained only in memory and regenerated when needed.
     *
     * @param delegate original repository
     * @return generated mapping
     * @throws IOException if it was any error during operation
     */
    private ProjectIndex readExternalToInternalMap(Repository delegate) throws IOException {
        var treeRevisionBefore = getRootTreeRevision(delegate);
        if (treeRevisionBefore != null) {
            var cached = indexesByTreeRevision.get(treeRevisionBefore);
            if (cached != null) {
                return cached.copy();
            }
        }

        var index = generateExternalToInternalMap(delegate);
        var treeRevisionAfter = getRootTreeRevision(delegate);
        if (treeRevisionBefore != null && treeRevisionBefore.equals(treeRevisionAfter)) {
            indexesByTreeRevision.putIfAbsent(treeRevisionBefore, index.copy());
        }
        return index;
    }

    private static @Nullable String getRootTreeRevision(Repository repository) throws IOException {
        if (!(repository instanceof BranchRepository branchRepository) || !repository.supports().branches()) {
            return null;
        }
        var branch = branchRepository.getBranch();
        if (StringUtils.isBlank(branch)) {
            return null;
        }
        var revision = branchRepository.getBranchTreeRevisions(List.of(branch), "").get(branch);
        return revision == null ? null : revision.treeRevision();
    }

    /**
     * Detect existing projects based on rules.xml. When Excel file discovery is enabled, a folder without a descriptor
     * is also a project if it contains an Excel file in its root.
     *
     * <p>Every project keeps the name its descriptor declares. Several folders may declare the same name; they stay
     * separate projects, told apart by the folder they live in.
     *
     * @param delegate repository to detect projects in
     * @return generated mapping
     */
    private ProjectIndex generateExternalToInternalMap(Repository delegate) throws IOException {
        var externalToInternal = new ProjectIndex();
        var folderQueue = new ArrayDeque<>(delegate.listFolders(""));

        while (!folderQueue.isEmpty()) {
            var folderData = folderQueue.poll();
            var folderPath = folderData.getName();

            var projectInfo = tryResolveProjectFromDescriptor(folderPath, delegate);
            if (projectInfo == null && includeExcelFilesInProjectDiscovery) {
                projectInfo = tryResolveProjectFromExcelFiles(folderPath, delegate);
            }

            if (projectInfo == null) {
                // No project found, add subfolders for further exploration
                folderQueue.addAll(delegate.listFolders(folderPath + "/"));
            } else {
                externalToInternal.getProjects().add(projectInfo);
            }
        }

        return externalToInternal;
    }

    /**
     * Attempts to resolve a project from a rules.xml descriptor file.
     *
     * @param folderPath the folder path to check
     * @param delegate   the repository
     * @return the resolved ProjectInfo, or null if no project was resolved
     * @throws IOException if an error occurs while reading the descriptor
     */
    private ProjectInfo tryResolveProjectFromDescriptor(String folderPath, Repository delegate) throws IOException {
        var descriptorPath = folderPath + "/rules.xml";
        var rulesDescriptor = delegate.check(descriptorPath);

        if (rulesDescriptor == null) {
            return null;
        }

        var descriptorRevision = rulesDescriptor.getUniqueId();
        var descriptorName = descriptorRevision == null ? null
                : projectNamesByDescriptorRevision.get(descriptorRevision);
        if (descriptorName == null) {
            var fileItem = delegate.read(descriptorPath);
            if (fileItem == null) {
                // Deleted by another program after it was found
                return null;
            }
            String declaredName;
            try (var stream = fileItem.getStream()) {
                // A nameless descriptor is cached as an empty name, so it is not read and parsed again.
                declaredName = Objects.requireNonNullElse(ProjectDescriptor.readName(stream), "");
            }
            if (descriptorRevision != null) {
                projectNamesByDescriptorRevision.putIfAbsent(descriptorRevision, declaredName);
            }
            descriptorName = declaredName;
        }

        var projectName = ProjectDescriptor.resolveName(descriptorName, FileUtils.getName(folderPath));
        return new ProjectInfo(projectName, folderPath);
    }

    /**
     * Attempts to resolve a project by finding Excel files in the folder.
     * Only looks for Excel files directly in the specified folder, not in subfolders.
     *
     * @param folderPath the folder path to check
     * @param delegate   the repository
     * @return the resolved ProjectInfo, or null if no project was resolved
     * @throws IOException if an error occurs while listing or reading files
     */
    private ProjectInfo tryResolveProjectFromExcelFiles(String folderPath, Repository delegate) throws IOException {
        var allFiles = delegate.list(folderPath + "/");

        for (FileData fileData : allFiles) {
            if (isExcelFileInFolderRoot(fileData, folderPath)) {
                return new ProjectInfo(FileUtils.getName(folderPath), folderPath);
            }
        }

        return null;
    }

    /**
     * Checks if a file is an Excel file located directly in the specified folder.
     *
     * @param fileData   the file to check
     * @param folderPath the folder path to compare against
     * @return true if the file is an Excel file in the folder root, false otherwise
     */
    private boolean isExcelFileInFolderRoot(FileData fileData, String folderPath) {
        var filePath = fileData.getName();
        // Ensure the file is directly in folderPath, not in a subfolder
        var idx = filePath.lastIndexOf('/');
        if (idx < 0) {
            return false;
        }
        var parentPath = filePath.substring(0, idx);
        if (!Objects.equals(parentPath, folderPath)) {
            return false;
        }
        String fileName = FileUtils.getName(filePath);
        return FileTypeHelper.isExcelFile(fileName);
    }

    /**
     * Rebuilds the mapping.
     *
     * <p>When the repository cannot be read, the mapping in use is kept until the next rebuild. The first mapping is
     * empty then.
     */
    private void refreshMapping() {
        rebuildLock.lock();
        var scannedOver = indexCache.get();
        try {
            rebuildIndex();
        } catch (IOException e) {
            log.error(e.getMessage(), e);
            // A mapping changed during the scan is newer than the one kept
            publish(scannedOver, scannedOver == null ? new ProjectIndex() : scannedOver.getCopy());
        } finally {
            rebuildLock.unlock();
        }
    }

    /**
     * Scans the repository and puts the mapping it finds in use.
     *
     * <p>One thread at a time rebuilds the mapping. The scan reads the repository without holding
     * {@link #indexLock}, so the current mapping stays readable meanwhile.
     *
     * <p>A save, a deletion or an added project may change the mapping during the scan. The scan is older than such a
     * change, so the repository is scanned again, and the change is kept.
     *
     * <p>The projects the scan finds or misses compared with the scan before it were added or removed outside OpenL
     * Studio, such as by another program on disk: the listener given at the creation is told of them, in
     * the order of the scans. A project found of the paths written through this repository, or missed of the paths
     * deleted through it, during the scan or before it started, is not told. Nothing is told by the first scan, and a
     * scan that fails changes nothing the next one is compared with.
     */
    @Locked("rebuildLock")
    private void rebuildIndex() throws IOException {
        var listener = outsideChangesListener.get();
        ProjectIndexCache scannedOver;
        ProjectIndex index;
        long scan;
        Map<String, String> scanned = Map.of();
        do {
            scannedOver = indexCache.get();
            scan = scansStarted.incrementAndGet();
            index = readExternalToInternalMap(delegate);
            if (listener != null) {
                // Before the mapping in use adds the folders being saved, which the scan may not have found
                scanned = projectsByFolder(index);
            }
        } while (!publish(scannedOver, index));
        if (listener != null) {
            var changes = changesSince(scanned, scan);
            // Told while the lock is held, so the changes of two scans are told in their order
            if (!changes.isEmpty()) {
                listener.accept(changes);
            }
        }
    }

    /**
     * The projects the scan found and the last scan did not, and the other way round, told apart by their folders,
     * but those found of the paths written through this repository and those missed of the paths deleted through it.
     * The scan is kept for the next one, and the changes done before it started are forgotten.
     *
     * @return the changes, none for the first scan
     */
    private ProjectsChangedOutside changesSince(Map<String, String> scanned, long scan) {
        var last = Objects.requireNonNullElse(lastScan, scanned);
        lastScan = scanned;
        var changes = new ProjectsChangedOutside(delegate.getId(),
                leftOut(notIn(scanned, last), ownSaves),
                leftOut(notIn(last, scanned), ownDeletions));
        ownSaves.values().removeIf(change -> change.forgottenBy(scan));
        ownDeletions.values().removeIf(change -> change.forgottenBy(scan));
        return changes;
    }

    /** The projects but those whose folders, or paths in them, are among the changes made through this repository. */
    private static List<ProjectsChangedOutside.Project> leftOut(List<ProjectsChangedOutside.Project> projects,
                                                                Map<String, OwnChange> changes) {
        return projects.stream()
                .filter(project -> changes.keySet()
                        .stream()
                        .noneMatch(path -> path.equals(project.path()) || path.startsWith(project.path() + "/")))
                .toList();
    }

    /** The projects, by folder, whose folders the other projects do not have. */
    private static List<ProjectsChangedOutside.Project> notIn(Map<String, String> projects,
                                                             Map<String, String> others) {
        return projects.entrySet()
                .stream()
                .filter(project -> !others.containsKey(project.getKey()))
                .map(project -> new ProjectsChangedOutside.Project(project.getValue(), project.getKey()))
                .toList();
    }

    private static Map<String, String> projectsByFolder(ProjectIndex index) {
        return index.getProjects()
                .stream()
                .collect(Collectors.toMap(ProjectInfo::getPath, ProjectInfo::getName, (first, next) -> first));
    }

    /**
     * Puts the index in use, unless the mapping has changed since the one given was in use. The folders being saved
     * keep their new mapping.
     */
    @Locked.Write("indexLock")
    private boolean publish(@Nullable ProjectIndexCache scannedOver, ProjectIndex index) {
        foldersBeingMapped.forEach(folderData -> map(index, folderData));
        return indexCache.compareAndSet(scannedOver, new ProjectIndexCache(index));
    }

    private ProjectIndex updateConfigFile(FileData folderData) {
        if (folderData.getAdditionalData(FileMappingData.class) == null) {
            log.warn("Unexpected behavior: FileMappingData is absent.");
            return getUpToDateMapping();
        }

        // We must ensure that our externalToInternal.getProjects() is up to date.
        refreshExpiredMapping();
        indexLock.writeLock().lock();
        try {
            var projectIndex = currentMappingCopy();
            map(projectIndex, folderData);

            // Update in-memory index
            indexCache.set(new ProjectIndexCache(projectIndex));
            return projectIndex;
        } finally {
            indexLock.writeLock().unlock();
        }
    }

    /** Maps the folder the data is written to under the external path of its {@link FileMappingData}. */
    private void map(ProjectIndex projectIndex, FileData folderData) {
        var mappingData = Objects.requireNonNull(folderData.getAdditionalData(FileMappingData.class));
        var externalPath = mappingData.getExternalPath();
        String projectName = externalPath.startsWith(baseFolder) ? externalPath.substring(baseFolder.length())
                : externalPath;
        findProject(projectIndex, folderData).ifPresentOrElse(project -> project.setName(projectName),
                () -> projectIndex.getProjects().add(new ProjectInfo(projectName, mappingData.getInternalPath())));
    }

    /**
     * Reads the project name from a rules.xml descriptor, or uses the folder name when the descriptor
     * has no project name. The naming rule is shared with {@link ProjectDescriptor#resolveName}.
     *
     * @param inputStream rules.xml content
     * @param folderPath  project folder path
     * @return the project name, never blank
     */
    private String getProjectName(InputStream inputStream, String folderPath) {
        return ProjectDescriptor.resolveName(ProjectDescriptor.readName(inputStream), FileUtils.getName(folderPath));
    }

    private boolean isUpdateConfigNeeded(FileData folderData) {
        var mappingData = folderData.getAdditionalData(FileMappingData.class);
        if (mappingData != null) {
            var internalPath = mappingData.getInternalPath();
            var externalPath = baseFolder + getUpToDateMapping().getProjects()
                    .stream()
                    .filter(p -> p.getPath().equals(internalPath))
                    .findFirst()
                    .map(this::getMappedName)
                    .orElse("");
            return !externalPath.equals(mappingData.getExternalPath());
        }
        return false;
    }

    @Override
    public boolean isValidBranchName(String branch) {
        return !delegate.supports().branches() || ((BranchRepository) delegate).isValidBranchName(branch);
    }

    @Override
    public boolean branchExists(String branch) throws IOException {
        return delegate.supports().branches() && ((BranchRepository) delegate).branchExists(branch);
    }

    @Override
    public String getRealPath(String externalPath) {
        return toInternal(currentMapping(), externalPath);
    }

    @Override
    public String getBusinessName(String mappedName) {
        var separatorIndex = mappedName.lastIndexOf(SEPARATOR);
        if (separatorIndex >= 0) {
            var projectName = mappedName.substring(0, separatorIndex);
            var subFolderIndex = mappedName.indexOf('/', separatorIndex + 1);
            return subFolderIndex >= 0 ? projectName + mappedName.substring(subFolderIndex) : projectName;
        }
        return mappedName;
    }

    @Override
    public String getMappedName(String businessName, String path) {
        return businessName + MappedRepository.SEPARATOR + getHash(path);
    }

    private String getMappedName(ProjectInfo project) {
        return getMappedName(project.getName(), project.getPath());
    }

    @Override
    public String findMappedName(String internalPath) {
        var mapping = getUpToDateMapping();
        Optional<ProjectInfo> projectInfo = mapping.getProjects()
                .stream()
                .filter(p -> internalPath.equals(p.getPath()) || internalPath.startsWith(p.getPath() + "/"))
                .findFirst();
        return projectInfo.map(p -> {
            var mappedProjectName = baseFolder + getMappedName(p);
            if (internalPath.equals(p.getPath())) {
                return mappedProjectName;
            }
            return mappedProjectName + internalPath.substring(p.getPath().length());
        }).orElse(null);
    }

    /**
     * The hash a folder is named by, computed once per folder.
     *
     * <p>A repository holds far fewer folders than the cache admits. Beyond that the memo is starting to hold
     * folders nobody asks about any more, so it is dropped and filled again.
     */
    private String getHash(String path) {
        if (StringUtils.isEmpty(path)) {
            return "";
        }
        var hash = hashesByPath.get(path);
        if (hash == null) {
            hash = HashingUtils.sha256Hex(path);
            if (hashesByPath.size() >= FOLDER_HASH_CACHE_CAPACITY) {
                hashesByPath.clear();
            }
            hashesByPath.put(path, hash);
        }
        return hash;
    }

    @Override
    public boolean isBranchProtected(String branch) {
        return ((BranchRepository) delegate).isBranchProtected(branch);
    }
}
