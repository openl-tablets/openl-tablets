package org.openl.rules.repository.git;

import static org.openl.rules.repository.api.Repository.validatePath;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import lombok.Getter;
import lombok.Locked;
import lombok.Setter;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.eclipse.jgit.api.CommitCommand;
import org.eclipse.jgit.api.CreateBranchCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ListBranchCommand;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.api.MergeResult;
import org.eclipse.jgit.api.PushCommand;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.api.errors.CheckoutConflictException;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.api.errors.RefAlreadyExistsException;
import org.eclipse.jgit.api.errors.TransportException;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheCheckout;
import org.eclipse.jgit.errors.AmbiguousObjectException;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.errors.NoRemoteRepositoryException;
import org.eclipse.jgit.errors.RevisionSyntaxException;
import org.eclipse.jgit.hooks.CommitMsgHook;
import org.eclipse.jgit.hooks.PreCommitHook;
import org.eclipse.jgit.hooks.PrePushHook;
import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.internal.storage.file.GC;
import org.eclipse.jgit.internal.storage.file.LockFile;
import org.eclipse.jgit.lfs.BuiltinLFS;
import org.eclipse.jgit.lfs.LfsBlobFilter;
import org.eclipse.jgit.lfs.LfsPointer;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.CoreConfig;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectIdRef;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.merge.MergeMessageFormatter;
import org.eclipse.jgit.merge.MergeStrategy;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.AuthorRevFilter;
import org.eclipse.jgit.revwalk.filter.MessageRevFilter;
import org.eclipse.jgit.revwalk.filter.OrRevFilter;
import org.eclipse.jgit.revwalk.filter.PatternMatchRevFilter;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.revwalk.filter.SubStringRevFilter;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.FetchResult;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefLeaseSpec;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.TagOpt;
import org.eclipse.jgit.transport.TrackingRefUpdate;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.treewalk.FileTreeIterator;
import org.eclipse.jgit.treewalk.NameConflictTreeWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.eclipse.jgit.util.LfsFactory;
import org.eclipse.jgit.util.RawCharSequence;
import org.eclipse.jgit.util.io.NullOutputStream;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.IgnoringRepository;
import org.openl.rules.repository.PathPatterns;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.ConflictResolveData;
import org.openl.rules.repository.api.Features;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileChange;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.MergeOutcome;
import org.openl.rules.repository.api.MergePublishing;
import org.openl.rules.repository.api.MergeScope;
import org.openl.rules.repository.api.MergedWorkbook;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.RevisionChanges;
import org.openl.rules.repository.api.UnmergedChanges;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.common.ChangesMonitor;
import org.openl.rules.repository.common.RevisionGetter;
import org.openl.rules.xls.merge.XlsWorkbookMerger;
import org.openl.rules.xls.merge.diff.DiffStatus;
import org.openl.rules.xls.merge.diff.WorkbookDiffResult;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;
import org.openl.util.StringUtils;

@Slf4j
public class GitRepository implements BranchRepository, IgnoringRepository, Closeable {
    /** The HTTP status of a refused account, 401 or 403, as a word of its own. */
    private static final Pattern REFUSED_STATUS = Pattern.compile("(?:^|[\\s:])40[13](?:\\s|$)");
    /** A URL in a message, whose port or path may hold a number read as a status otherwise. */
    private static final Pattern URL = Pattern.compile("\\S+://\\S*");

    /**
     * Keeps the paths where the first two trees of a walk differ. A folder they hold alike is not entered, however
     * much the other trees changed in it.
     */
    private static final TreeFilter FIRST_TWO_DIFFER = new TreeFilter() {
        @Override
        public boolean include(TreeWalk walker) {
            return !sameEntry(walker, 0, 1);
        }

        @Override
        public boolean shouldBeRecursive() {
            return false;
        }

        @Override
        public TreeFilter clone() {
            return this;
        }
    };

    @Getter
    @Setter
    private String id;
    @Getter
    @Setter
    private String name;
    @Setter
    private String uri;
    @Setter
    private String login;
    @Setter
    private String password;
    @Setter
    private String localRepositoriesFolder;
    @Getter
    private String branch = Constants.MASTER;
    @Getter
    private String baseBranch = branch;
    private String tagPrefix = StringUtils.EMPTY;
    @Setter
    private int listenerTimerPeriod = 10;
    @Setter
    private int connectionTimeout = 60;
    private volatile boolean noVerify;
    /** If null, don't modify "gc.autoDetach" state. Otherwise, save it as a git repository setting. */
    @Setter
    private Boolean gcAutoDetach;
    @Setter
    private int failedAuthenticationSeconds;
    @Setter
    private Integer maxAuthenticationAttempts;
    private Predicate<String> protectedBranchFilter = WildcardBranchNameFilter.NO_MATCH;
    /** The paths whose changes are no change of a project: a commit that changes only them is technical. */
    private IgnoredPaths ignoredPaths = IgnoredPaths.of(null);
    private PathPatterns protectedFiles = PathPatterns.NONE;

    private boolean useLFS;

    private ChangesMonitor monitor;
    private final AtomicReference<Git> git = new AtomicReference<>();
    /** Shared by every branch of the repository, as they share its commits. */
    private MergeBases mergeBases = new MergeBases();
    private TagNames tagNames = new TagNames();
    /** The folders read last, whose latest changes are not asked for yet. */
    private @Nullable FirstCommits folderCommits;

    private Git git() {
        return git.get();
    }
    private GitRootFactory gitRootFactory;
    private File localGitRoot;
    private boolean remote;
    private NotResettableCredentialsProvider credentialsProvider;

    private ReadWriteLock repositoryLock = new ReentrantReadWriteLock();
    private ReentrantLock remoteRepoLock = new ReentrantLock();
    /** The locks of the LFS files by their ids. A lock is kept for each file read since the start. */
    private ConcurrentMap<String, Lock> lfsDownloadLocks = new ConcurrentHashMap<>();

    private boolean closed;
    /** Whether this is a view of a branch, which shares the Git and the monitor of the repository it is made from. */
    private boolean branchView;

    @Override
    public List<FileData> list(String path) throws IOException {
        initializeGit(true);

        if (isEmpty()) {
            return List.of();
        }
        var objectId = resolveBranchId();
        if (objectId == null) {
            return List.of();
        }
        return iterate(path, new ListCommand(objectId));
    }

    @Override
    public FileData check(String name) throws IOException {
        initializeGit(true);

        return iterate(name, new CheckCommand());
    }

    @Override
    public FileItem read(String name) throws IOException {
        initializeGit(true);

        return iterate(name, new ReadCommand());
    }

    @Override
    @SuppressWarnings("squid:S2095") // resources are closed by IOUtils
    public FileData save(FileData data, InputStream stream) throws IOException {
        initializeGit(true);

        var writeLock = repositoryLock.writeLock();
        log.debug("save(data, stream): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            saveSingleFile(data, stream);
        } catch (IOException e) {
            reset();
            throw e;
        } catch (Exception e) {
            reset();
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("save(data, stream): unlock");
        }

        monitor.fireOnChange();

        return check(data.getName());
    }

    // Checking a saved file throws an IOException, which a stream lambda cannot pass on.
    @SuppressWarnings("java:S9391")
    @Override
    public List<FileData> save(List<FileItem> fileItems) throws IOException {
        initializeGit(true);

        var result = new ArrayList<FileData>();
        var writeLock = repositoryLock.writeLock();
        String firstCommitId = null;
        log.debug("save(multipleFiles): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            checkoutForcedOrReset(branch);

            for (FileItem fileItem : fileItems) {
                var commit = createCommit(fileItem.getData(), fileItem.getStream());
                if (firstCommitId == null) {
                    firstCommitId = commit.getId().getName();
                }

                resolveAndMerge(fileItem.getData(), false, commit);
                addTagToCommit(commit, firstCommitId, fileItem.getData().getAuthor());
            }
            push();
        } catch (IOException e) {
            reset(firstCommitId);
            throw e;
        } catch (Exception e) {
            reset(firstCommitId);
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("save(multipleFiles): unlock");
        }
        monitor.fireOnChange();

        for (FileItem fileItem : fileItems) {
            result.add(check(fileItem.getData().getName()));
        }
        return result;
    }

    private void saveSingleFile(FileData data, InputStream stream) throws IOException {
        String commitId = null;
        try {
            var checkoutOldVersion = checkoutBaseVersion(data);
            var commit = createCommit(data, stream);
            commitId = commit.getId().getName();

            resolveAndMerge(data, checkoutOldVersion, commit);
            addTagToCommit(commit, data.getAuthor());

            push();
        } catch (IOException e) {
            reset(commitId);
            throw e;
        } catch (Exception e) {
            reset(commitId);
            throw new IOException(e.getMessage(), e);
        }
    }

    private RevCommit createCommit(FileData data, InputStream stream) throws GitAPIException, IOException {
        var fileInRepository = data.getName();

        var file = writableWorkTreeFile(fileInRepository);
        createParent(file);
        IOUtils.copyAndClose(stream, new FileOutputStream(file));

        git().add().addFilepattern(fileInRepository).call();
        return git().commit()
                .setMessage(getCommitMessage(data))
                .setOnly(fileInRepository)
                .setNoVerify(noVerify)
                .setCommitter(committerName(data.getAuthor()), committerEmail(data.getAuthor()))
                .call();
    }

    @Override
    public boolean delete(FileData data) throws IOException {
        initializeGit(true);

        if (deleteInternal(data)) {
            monitor.fireOnChange();
            return true;
        }
        return false;
    }

    private boolean deleteInternal(FileData data) throws IOException {
        String commitId = null;

        var writeLock = repositoryLock.writeLock();
        log.debug("delete(): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            checkoutForcedOrReset(branch);

            var fileName = data.getName();
            var file = workTreeFile(fileName);
            if (!isInWorkTree(file)) {
                return false;
            }

            git().rm().addFilepattern(fileName).call();
            var commit = git().commit()
                    .setMessage(getCommitMessage(data))
                    .setOnly(fileName)
                    .setNoVerify(noVerify)
                    .setCommitter(committerName(data.getAuthor()), committerEmail(data.getAuthor()))
                    .call();
            commitId = commit.getId().getName();

            addTagToCommit(commit, data.getAuthor());

            push();

        } catch (IOException e) {
            log.error(e.getMessage(), e);
            reset(commitId);
            throw e;
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            reset(commitId);
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("delete(): unlock");
        }

        return true;
    }

    @Override
    public boolean delete(List<FileData> data) throws IOException {
        initializeGit(true);

        var deleted = false;
        for (FileData f : data) {
            deleted |= deleteInternal(f);
        }
        if (deleted) {
            monitor.fireOnChange();
        }
        return deleted;
    }

    private FileData copy(String srcName, FileData destData) throws IOException {
        String commitId = null;

        var writeLock = repositoryLock.writeLock();
        log.debug("copy(): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            checkoutForcedOrReset(branch);

            // The stored file, not the work tree one: a clone an older version checked out can hold other line breaks
            var src = iterateBranch(git().getRepository(), srcName, new ReadCommand());
            if (src == null) {
                throw new FileNotFoundException(srcName);
            }
            var dest = writableWorkTreeFile(destData.getName());
            createParent(dest);
            try (var stream = src.getStream()) {
                Files.copy(stream, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            // An executable file stays executable: the checkout gave the source the mode it is stored with
            var fs = git().getRepository().getFS();
            fs.setExecute(dest, fs.canExecute(workTreeFile(srcName)));

            git().add().addFilepattern(destData.getName()).call();
            var commit = git().commit()
                    .setMessage(getCommitMessage(destData))
                    .setNoVerify(noVerify)
                    .setCommitter(committerName(destData.getAuthor()), committerEmail(destData.getAuthor()))
                    .call();
            commitId = commit.getId().getName();

            addTagToCommit(commit, destData.getAuthor());

            push();
        } catch (IOException e) {
            reset(commitId);
            throw e;
        } catch (Exception e) {
            reset(commitId);
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("copy(): unlock");
        }

        monitor.fireOnChange();

        return check(destData.getName());
    }

    @Override
    public void setListener(Listener callback) {
        if (monitor != null) {
            monitor.setListener(callback);
        }
    }

    @Override
    public List<FileData> listHistory(String name) throws IOException {
        initializeGit(true);

        return iterateHistory(name, new ListHistoryVisitor(), null, false, Pageable.unpaged());
    }

    @Override
    public List<FileData> listHistory(String name, String globalFilter, boolean techRevs, Pageable page) throws IOException {
        initializeGit(true);
        return iterateHistory(name, new ListHistoryVisitor(), globalFilter, techRevs, page);
    }

    @Override
    public List<FileData> listFiles(String path, String version) throws IOException {
        initializeGit(true);

        return parseHistory(path, version, new ListFilesHistoryVisitor());
    }

    @Override
    public FileData checkHistory(String name, String version) throws IOException {
        initializeGit(true);

        return parseHistory(name, version, new CheckHistoryVisitor());
    }

    @Override
    public FileItem readHistory(String name, String version) throws IOException {
        initializeGit(true);

        return parseHistory(name, version, new ReadHistoryVisitor());
    }

    @Override
    public boolean deleteHistory(FileData data) throws IOException {
        initializeGit(true);

        return data.getVersion() == null && delete(data);
    }

    // The finally block closes the streams of a whole list of items, which try-with-resources cannot declare.
    @SuppressWarnings("java:S2093")
    @Override
    public FileData copyHistory(String srcName, FileData destData, String version) throws IOException {
        initializeGit(true);

        if (version == null) {
            return copy(srcName, destData);
        }

        var writeLock = repositoryLock.writeLock();
        log.debug("copyHistory(): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            checkoutForcedOrReset(branch);

            if (isFolderOfVersion(srcName, version)) {
                var files = new ArrayList<FileItem>();
                try {
                    var fileData = listFiles(srcName + "/", version);
                    for (FileData data : fileData) {
                        var fileFrom = data.getName();
                        var fileItem = readHistory(fileFrom, data.getVersion());
                        var fileTo = destData.getName() + fileFrom.substring(srcName.length());
                        files.add(new FileItem(fileTo, fileItem.getStream()));
                    }
                    saveMultipleFiles(destData, files, ChangesetType.FULL);
                } finally {
                    for (FileItem file : files) {
                        IOUtils.closeQuietly(file.getStream());
                    }
                }
            } else {
                FileItem fileItem = null;
                try {
                    fileItem = readHistory(srcName, version);
                    if (fileItem == null) {
                        throw new FileNotFoundException(
                                "The version '%s' of the file '%s' is not found.".formatted(version, srcName));
                    }

                    destData.setSize(fileItem.getData().getSize());

                    saveSingleFile(destData, fileItem.getStream());
                } finally {
                    if (fileItem != null) {
                        IOUtils.closeQuietly(fileItem.getStream());
                    }
                }
            }
        } catch (IOException e) {
            reset();
            throw e;
        } catch (Exception e) {
            reset();
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("copyHistory(): unlock");
        }

        monitor.fireOnChange();
        return check(destData.getName());
    }

    @Override
    public void validateConnection() throws IOException {
        initializeGit(true);
        if (remote) {
            try {
                initLfsCredentials();
                git().fetch()
                        .setCredentialsProvider(credentialsProvider)
                        .setTimeout(connectionTimeout)
                        .setDryRun(true)
                        .call();
            } catch (GitAPIException e) {
                throw new IOException(e);
            } finally {
                resetLfsCredentials();
            }
        }
    }

    public void initialize(GitRootFactory gitRootFactory) {
        this.gitRootFactory = gitRootFactory;

        initializeGit(false);

        monitor = new ChangesMonitor(new GitRevisionGetter(), listenerTimerPeriod);
    }

    private void initializeGit(boolean failOnError) {
        if (git() != null) {
            return;
        }

        var writeLock = repositoryLock.writeLock();
        writeLock.lock();
        try {
            log.debug("initialize(): lock");

            if (git() != null) {
                return;
            }

            if (StringUtils.isNotBlank(login) && StringUtils.isNotBlank(password)) {
                credentialsProvider = new NotResettableCredentialsProvider(login,
                        password,
                        name,
                        failedAuthenticationSeconds,
                        maxAuthenticationAttempts);
            }


            // If LFS is enabled, we will use only built-in LFS.
            BuiltinLFS.register();

            @SuppressWarnings("PathTraversal") //Both URI and localRepositoriesFolder only could be changed by administrators
            var gitRoot = gitRootFactory.create(id, uri, localRepositoriesFolder);
            this.localGitRoot = gitRoot.localGitRoot();
            this.remote = gitRoot.remote();

            if (gitRoot.empty()) {
                createLocalRepository(gitRoot.remote());
            }

            git.set(Git.open(getLocalGitRoot()));
            updateGitConfigs();

            // Track all remote branches as local branches
            trackRemoteBranches(git());

            // Check if we should skip hooks.
            detectCanRunHooks();

            var shouldFastForward = gitRoot.remote() && !gitRoot.empty();
            if (shouldFastForward) {
                try {
                    configureBuiltInLFS(git().getRepository());

                    initLfsCredentials();
                    var fetchResult = fetchAll();
                    doFastForward(fetchResult);
                    fastForwardNotMergedCommits(fetchResult);
                } finally {
                    resetLfsCredentials();
                }
            }

            if (credentialsProvider != null) {
                credentialsProvider.successAuthentication(GitActionType.INIT);
            }
            tryToUnlockIndex();
        } catch (Exception e) {
            closeGitQuietly();
            if (failOnError) {
                throwClearException(e);
            } else {
                log.error(e.getMessage(), e);
            }
        } finally {
            writeLock.unlock();
            log.debug("initialize(): unlock");
        }
    }

    private void createLocalRepository(boolean remote) throws IOException, GitAPIException {
        if (remote) {
            cloneRemoteRepository();
        } else {
            initLocalRepository();
        }
    }

    private void closeGitQuietly() {
        if (git() != null) {
            try {
                git().close();
            } catch (Exception ignored) {
                // safe to ignore: close failure should not mask the original exception
            }
            git.set(null);
        }
    }

    /**
     * NOTE: It will not work properly, If multiple Git instances will be configured to the same folder. We assume, that
     * only ONE git instance will be configured to the same repo folder at the same time! Because it will be deleted and
     * may result unexpected behaviour!
     */
    private void tryToUnlockIndex() {
        // try to unlock index if locked
        if (!LockFile.unlock(git().getRepository().getIndexFile())) {
            log.warn("Failed to unlock index for '{}' repository", name);
        }
    }

    private void cloneRemoteRepository() throws IOException, GitAPIException {
        try {
            var cloneCommand = Git.cloneRepository()
                    .setURI(uri)
                    .setDirectory(getLocalGitRoot())
                    .setBranch(branch)
                    .setNoCheckout(true)
                    .setCloneAllBranches(true);

            var credentials = getCredentialsProvider(GitActionType.CLONE);
            if (credentials != null) {
                cloneCommand.setCredentialsProvider(credentials);
            }

            // A clone that fails after it is made is closed before its folder is deleted
            try (var cloned = cloneCommand.call()) {
                successAuthentication(GitActionType.CLONE);

                // After cloning without checkout we don't have HEAD and local branches. Need to create them.
                trackRemoteBranches(cloned);

                // Detect if our repository needs to use built-in LFS.
                configureBuiltInLFS(cloned.getRepository());

                // The first checkout writes the files as stored, whatever core.autocrlf the host's git config sets
                var config = cloned.getRepository().getConfig();
                keepLineBreaks(config);
                config.save();

                // Checkout after clone with LFS enabled.
                initLfsCredentials();
                cloned.checkout().setName(branch).setForced(true).call();
            }
        } catch (Exception e) {
            FileUtils.deleteQuietly(getLocalGitRoot());
            throw e;
        } finally {
            resetLfsCredentials();
        }
    }

    private void initLocalRepository() throws IOException, GitAPIException {
        try {
            var repo = Git.init().setDirectory(getLocalGitRoot()).call();
            repo.close();
        } catch (Exception e) {
            FileUtils.deleteQuietly(getLocalGitRoot());
            throw e;
        } finally {
            resetLfsCredentials();
        }
    }

    private void updateGitConfigs() throws IOException {
        var config = git().getRepository().getConfig();

        keepLineBreaks(config);
        if (gcAutoDetach != null) {
            config.setBoolean(ConfigConstants.CONFIG_GC_SECTION,
                    null,
                    ConfigConstants.CONFIG_KEY_AUTODETACH,
                    gcAutoDetach);
        }

        config.save();
    }

    /**
     * Keeps the line breaks of the files: core.autocrlf of the host's git config does not convert them.
     */
    private static void keepLineBreaks(Config config) {
        config.setEnum(ConfigConstants.CONFIG_CORE_SECTION,
                null,
                ConfigConstants.CONFIG_KEY_AUTOCRLF,
                CoreConfig.AutoCRLF.FALSE);
    }

    private void trackRemoteBranches(Git git) throws GitAPIException {
        List<Ref> remoteBranches = git.branchList().setListMode(ListBranchCommand.ListMode.REMOTE).call();
        var localBranches = getAvailableBranches(git);
        var remotePrefix = Constants.R_REMOTES + Constants.DEFAULT_REMOTE_NAME + "/";
        for (Ref remoteBranch : remoteBranches) {
            var branchName = trackedBranchName(remoteBranch, remotePrefix);
            try {
                if (branchName != null && !localBranches.contains(branchName)) {
                    createRemoteTrackingBranch(git, branchName);
                }
            } catch (RefAlreadyExistsException e) {
                // the error may appear on non-case sensitive OS
                log.warn(
                        "The branch '{}' will not be tracked because a branch with the same name already exists. Branches with the same name, but different capitalization do not work on non-case sensitive OS.",
                        remoteBranch.getName());
            }
        }
    }

    /**
     * The name of the local branch that tracks the remote branch, or {@code null} when the remote branch is not tracked.
     */
    private static @Nullable String trackedBranchName(Ref remoteBranch, String remotePrefix) {
        if (remoteBranch.isSymbolic()) {
            log.debug("Skip the symbolic branch '{}'.", remoteBranch.getName());
            return null;
        }
        if (!remoteBranch.getName().startsWith(remotePrefix)) {
            log.warn("The branch {} will not be tracked", remoteBranch.getName());
            return null;
        }
        return remoteBranch.getName().substring(remotePrefix.length());
    }

    private void detectCanRunHooks() {
        noVerify = false;
        var hookDir = new File(git().getRepository().getDirectory(), Constants.HOOKS);
        var preCommitHook = new File(hookDir, PreCommitHook.NAME);
        var commitMsgHook = new File(hookDir, CommitMsgHook.NAME);
        if (!preCommitHook.isFile() && !commitMsgHook.isFile()) {
            log.debug("Hooks are absent");
            noVerify = true;
        } else {
            try {
                if (!Files.isExecutable(preCommitHook.toPath()) || !Files.isExecutable(commitMsgHook.toPath())) {
                    log.debug("Hook exists but not executable");
                    noVerify = true;
                }
            } catch (SecurityException e) {
                log.warn("Hook exists but there is no access to invoke the file.", e);
                noVerify = true;
            }
        }
    }

    private void throwClearException(Exception e) {
        Throwable cause = ExceptionUtils.getRootCause(e);
        if (cause == null) {
            cause = e;
        }

        // Unknown host
        if (cause instanceof UnknownHostException) {
            String error;
            final var message = cause.getMessage();
            if (message != null) {
                error = "Unknown host (%s) for URL %s.".formatted(message, shownUri());
            } else {
                error = "Unknown host for URL %s.".formatted(shownUri());
            }
            throw new IllegalArgumentException(error);
        } else if (cause instanceof NoRemoteRepositoryException) {
            throw new IllegalArgumentException("Remote repository \"%s\" does not exist.".formatted(shownUri()));
        }

        if (e instanceof TransportException) {
            try {
                if (new URIish(uri).getScheme() == null) {
                    throw new IllegalStateException("Incorrect URL.");
                }
            } catch (URISyntaxException uriSyntaxException) {
                throw new IllegalStateException("Incorrect URL.");
            }
        }

        // Other cases
        throw new IllegalStateException("Failed to initialize a repository: " + e.getMessage(), e);
    }

    /**
     * The address of the remote repository as a message shows it: without the user name and the password it may
     * carry, since either may be a token.
     */
    private String shownUri() {
        try {
            return new URIish(uri).setUser(null).setPass(null).toString();
        } catch (URISyntaxException e) {
            return uri;
        }
    }

    /**
     * Closes the repository. Closing a view of a branch leaves the repository it is made from, and its other views,
     * working.
     */
    @Override
    public void close() {
        closed = true;
        if (branchView) {
            return;
        }

        if (monitor != null) {
            monitor.release();
        }
        if (git() != null) {
            git().close();
            git.set(null);
        }
    }

    public void setBranch(String branch) {
        this.branch = StringUtils.isBlank(branch) ? Constants.MASTER : branch;
        this.baseBranch = this.branch;
    }

    public void setTagPrefix(String tagPrefix) {
        this.tagPrefix = StringUtils.trimToEmpty(tagPrefix);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A commit that changes only ignored files is a technical revision, and a full save of a folder keeps them.
     */
    @Override
    public void setIgnoredPaths(String setting) {
        this.ignoredPaths = IgnoredPaths.of(setting);
    }

    /**
     * Sets the protected files of every project, by patterns relative to the root of the project, such as
     * {@code pom.xml}: a commit that changes only them and the ignored files of a project is a technical revision of
     * it.
     *
     * @param setting the patterns separated by commas, see {@link ProjectFiles#PROTECTED_PROPERTY}
     */
    public void setProtectedFiles(String setting) {
        this.protectedFiles = PathPatterns.of(setting);
    }

    public void setProtectedBranches(String... patterns) {
        this.protectedBranchFilter = WildcardBranchNameFilter.create(patterns);
    }

    private static String committerName(UserInfo author) {
        if (author == null || StringUtils.isBlank(author.getName())) {
            throw new IllegalArgumentException("Commit author name is blank.");
        }
        return author.getName();
    }

    private static String committerEmail(UserInfo author) {
        return Optional.ofNullable(author.getEmail()).orElse("");
    }

    @Override
    public boolean isBranchProtected(String branch) {
        return protectedBranchFilter.test(branch);
    }

    private static TreeWalk buildTreeWalk(Repository repository,
                                          String path,
                                          RevTree tree) throws IOException {
        TreeWalk treeWalk;
        if (StringUtils.isEmpty(path)) {
            treeWalk = new TreeWalk(repository);
            treeWalk.addTree(tree);
            treeWalk.setRecursive(true);
            treeWalk.setPostOrderTraversal(false);
        } else {
            treeWalk = TreeWalk.forPath(repository, path, tree);
        }

        if (treeWalk == null) {
            throw new FileNotFoundException(
                    "Missed expected path '%s' in tree '%s'.".formatted(path, tree.getName()));
        }
        return treeWalk;
    }

    /**
     * The file or folder of the commit, read on first use: a file stands on the latest commit that changes it, and a
     * folder, such as a project, on the commit it is read from, the head of the branch, while it tells who changed it
     * last. The folders read from the same commit find their latest changes together: a project listing walks the
     * history once.
     */
    private FileData createFileData(TreeWalk dirWalk, String baseFolder, ObjectId start) {
        var fullPath = baseFolder + dirWalk.getPathString();
        var folder = FileMode.TREE.equals(dirWalk.getFileMode());
        var commits = folder ? folderCommits(start, fullPath) : new FirstCommits(this, start, fullPath);
        return withFolderId(new LazyFileData(branch,
                fullPath,
                this,
                commits,
                folder ? start : null,
                getFileId(dirWalk)), dirWalk);
    }

    /**
     * Gives a folder the id of its tree as its unique id: two revisions of a project hold it alike when the ids are
     * equal, as an older head of the branch that only other projects changed since.
     */
    private static FileData withFolderId(FileData data, TreeWalk dirWalk) {
        if (FileMode.TREE.equals(dirWalk.getFileMode(0))) {
            data.setUniqueId(dirWalk.getObjectId(0).getName());
        }
        return data;
    }

    @Synchronized
    private FirstCommits folderCommits(ObjectId start, String path) {
        if (folderCommits == null || !folderCommits.join(start, path)) {
            folderCommits = new FirstCommits(this, start, path);
        }
        return folderCommits;
    }

    /**
     * Whether the repository has no commits.
     *
     * <p>HEAD without a commit does not tell it alone: an operation on a branch the Git server has deleted leaves HEAD
     * on that branch, while the other branches keep their commits.
     */
    private boolean isEmpty() throws IOException {
        var repository = git().getRepository();
        var headRef = repository.exactRef(Constants.HEAD);
        return (headRef == null || headRef.getObjectId() == null)
                && repository.getRefDatabase().getRefsByPrefix(Constants.R_HEADS).isEmpty();
    }

    private ObjectId resolveBranchId() throws IOException {
        return resolveBranchId(git().getRepository());
    }

    // A branch is configured by an administrator or checked by isValidRefName in forBranch; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private @Nullable ObjectId resolveBranchId(Repository repository) throws IOException {
        return repository.findRef(branch) != null ? repository.resolve(branch) : null;
    }

    private FileData createFileData(TreeWalk dirWalk, RevCommit fileCommit) {
        var fullPath = dirWalk.getPathString();

        return withFolderId(new LazyFileData(branch,
                fullPath,
                this,
                fileCommit,
                getFileId(dirWalk)), dirWalk);
    }

    private @Nullable ObjectId getFileId(TreeWalk dirWalk) {
        var fileModeBits = dirWalk.getFileMode().getBits();
        return (fileModeBits & FileMode.TYPE_FILE) == 0 ? null : dirWalk.getObjectId(0);
    }

    ObjectId getLastRevision() throws GitAPIException, IOException {
        FetchResult fetchResult = null;

        var readLock = repositoryLock.readLock();

        if (remote) {
            readLock.lock();
            try {
                initLfsCredentials();

                var remoteLocked = remoteRepoLock.tryLock();
                if (!remoteLocked) {
                    // Skip because is already fetching by other thread.
                    return null;
                }
                try {
                    fetchResult = fetchAll();
                    if (isUpToDate(fetchResult)) {
                        fetchResult = null;
                    }
                } finally {
                    remoteRepoLock.unlock();
                }
            } finally {
                resetLfsCredentials();
                readLock.unlock();
            }
        }

        var branchesChanged = false;
        // A poll that fetched nothing new takes no write lock: a writer waiting behind a long read, such as the history
        // of a large repository, holds up every reader that comes after it.
        if (fetchResult != null) {
            var writeLock = repositoryLock.writeLock();
            log.debug("getLastRevision(): lock write");
            writeLock.lock();
            try {
                initLfsCredentials();

                branchesChanged = doFastForward(fetchResult);
                fastForwardNotMergedCommits(fetchResult);
            } finally {
                resetLfsCredentials();
                writeLock.unlock();
                log.debug("getLastRevision(): unlock write");
            }
        }

        if (branchesChanged) {
            monitor.fireOnChange();
        }

        readLock.lock();
        try {
            log.debug("getLastRevision(): lock");
            return git().getRepository().resolve(branch);
        } finally {
            readLock.unlock();
            log.debug("getLastRevision(): unlock");
        }
    }

    /**
     * @return true if the fetch moved no branch and the branch of this repository is where the remote one is, so neither
     * {@link #doFastForward} nor {@link #fastForwardNotMergedCommits} has anything to do
     */
    private boolean isUpToDate(FetchResult fetchResult) throws IOException {
        for (TrackingRefUpdate refUpdate : fetchResult.getTrackingRefUpdates()) {
            if (refUpdate.getResult() != RefUpdate.Result.NO_CHANGE) {
                return false;
            }
        }
        return differingHeads(fetchResult) == null;
    }

    /** The head of the branch of this repository and the one the fetch advertised for it, when they differ. */
    // A branch is configured by an administrator or checked by isValidRefName in forBranch; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private @Nullable Heads differingHeads(FetchResult fetchResult) throws IOException {
        var advertisedRef = fetchResult.getAdvertisedRef(Constants.R_HEADS + branch);
        var localRef = git().getRepository().findRef(branch);
        if (localRef == null || advertisedRef == null || localRef.getObjectId().equals(advertisedRef.getObjectId())) {
            return null;
        }
        return new Heads(localRef.getObjectId(), advertisedRef.getObjectId());
    }

    private record Heads(ObjectId local, ObjectId advertised) {
    }

    /**
     * @return true if need to force listener invocation. It can be if some branch was added or deleted.
     */
    private boolean doFastForward(FetchResult fetchResult) throws GitAPIException, IOException {
        var branchesChanged = false;
        for (TrackingRefUpdate refUpdate : fetchResult.getTrackingRefUpdates()) {
            var result = refUpdate.getResult();
            switch (result) {
                case FAST_FORWARD -> branchesChanged |= fastForward(refUpdate);
                case REJECTED_CURRENT_BRANCH -> checkoutForced(baseBranch); // On the next fetch the branch probably will be deleted
                case FORCED -> branchesChanged |= deleteRemovedBranch(refUpdate);
                case NEW -> branchesChanged |= trackNewBranch(refUpdate);
                case REJECTED -> branchesChanged |= forceUpdateBranch(refUpdate);
                case NO_CHANGE -> { /* Do nothing */ }
                default -> log.warn("Unsupported type of fetch result type: {}", result);
            }
        }

        return branchesChanged;
    }

    /** @return true if the fast-forwarded branch is not the branch of this repository */
    private boolean fastForward(TrackingRefUpdate refUpdate) throws IOException {
        moveForward(refUpdate.getRemoteName(), refUpdate.getNewObjectId());
        return isOtherBranch(refUpdate.getRemoteName());
    }

    /**
     * Moves the local branch to the fetched commit.
     *
     * <p>Only the reference moves. The shared work tree and its index stay as they are, even when they stand on this
     * branch, so every change must check its branch out by force first.
     *
     * <p>A branch that already has the commit, or has commits of its own, stays where it is. A branch without a local
     * one is not created: that happens when it is first used.
     */
    private void moveForward(String refName, ObjectId fetched) throws IOException {
        var update = git().getRepository().updateRef(refName);
        var local = update.getOldObjectId();
        if (local == null || isMergedInto(fetched, local, false)) {
            return;
        }
        update.setNewObjectId(fetched);
        update.setRefLogMessage("fast-forward from origin", false);
        var result = update.update();
        if (result != RefUpdate.Result.FAST_FORWARD) {
            log.warn("Cannot fast-forward '{}' from {} to {}: {}", refName, local.name(), fetched.name(), result);
        }
    }

    /**
     * Deletes the local branch, which was deleted in the remote repository.
     *
     * @return true if the branch is deleted
     */
    private boolean deleteRemovedBranch(TrackingRefUpdate refUpdate) throws GitAPIException, IOException {
        var remoteName = refUpdate.getRemoteName();
        if (!ObjectId.zeroId().equals(refUpdate.getNewObjectId()) || !remoteName.startsWith(Constants.R_HEADS)) {
            return false;
        }
        // Delete the branch
        String branchToDelete = Repository.shortenRefName(remoteName);
        String currentBranch = Repository.shortenRefName(git().getRepository().getFullBranch());
        if (branchToDelete.equals(currentBranch)) {
            var branchToCheckout = git().lsRemote()
                    .setCredentialsProvider(getCredentialsProvider(GitActionType.FETCH_ALL))
                    .callAsMap()
                    .get("HEAD")
                    .getObjectId()
                    .getName();
            checkoutForced(branchToCheckout);
        }
        git().branchDelete().setBranchNames(branchToDelete).setForce(true).call();
        return true;
    }

    /**
     * Tracks the branch, which was created in the remote repository.
     *
     * @return true if the branch is tracked
     */
    private boolean trackNewBranch(TrackingRefUpdate refUpdate) throws GitAPIException {
        var remoteName = refUpdate.getRemoteName();
        if (ObjectId.zeroId().equals(refUpdate.getOldObjectId()) && remoteName.startsWith(Constants.R_HEADS)) {
            createRemoteTrackingBranch(git(), Repository.shortenRefName(remoteName));
            return true;
        }
        return false;
    }

    /**
     * Resets the local branch to the remote one, whose update was rejected.
     *
     * @return true if the updated branch is not the branch of this repository
     */
    private boolean forceUpdateBranch(TrackingRefUpdate refUpdate) throws GitAPIException, IOException {
        if (!refUpdate.getRemoteName().startsWith(Constants.R_HEADS)) {
            return false;
        }
        // Force update for branch
        var fetched = git().fetch()
                .setCredentialsProvider(getCredentialsProvider(GitActionType.FETCH_ALL))
                .setForceUpdate(true)
                .setRefSpecs(refUpdate.getRemoteName() + ":" + refUpdate.getLocalName())
                .call();
        forgetFetchedTags(fetched);

        checkoutForced(refUpdate.getRemoteName());
        // Reset local branch to match remote
        git().reset().setMode(ResetCommand.ResetType.HARD)
                .setRef(refUpdate.getLocalName())
                .call();

        return isOtherBranch(refUpdate.getRemoteName());
    }

    private boolean isOtherBranch(String remoteName) {
        return !(Constants.R_HEADS + branch).equals(remoteName);
    }

    private void fastForwardNotMergedCommits(FetchResult fetchResult) throws IOException {
        // Support the case when for some reason commits were fetched but not merged to current branch earlier.
        // In this case fetchResult.getTrackingRefUpdates() can be empty.
        // If everything is merged into current branch, this method does nothing.
        // Obviously this method is not needed. It's invoked only to fix unexpected errors during work with repository.
        var heads = differingHeads(fetchResult);
        if (heads != null) {
            if (isMergedInto(heads.advertised(), heads.local(), false)) {
                // We enter here only if we have inconsistent repository state. Need additional investigation if this
                // occurred. For example this can happen if we discarded locally some commit but the branch didn't move
                // to the desired new HEAD.
                log.warn(
                        "Advertised commit is already merged into current head in branch '{}'. Current HEAD: {}, advertised ref: {}",
                        branch,
                        heads.local().name(),
                        heads.advertised().name());
            } else {
                // Typically this shouldn't occur. But if found such case, should fast-forward local repository and
                // write
                // warning for future investigation.
                log.warn(
                        "Found commits that are not fast forwarded in branch '{}'. Current HEAD: {}, advertised ref: {}",
                        branch,
                        heads.local().name(),
                        heads.advertised().name());
                moveForward(Constants.R_HEADS + branch, heads.advertised());
            }
        }
    }

    private void pull(String commitToRevert, UserInfo mergeAuthor) throws GitAPIException, IOException {
        if (!remote) {
            return;
        }

        FetchResult fetchResult;
        remoteRepoLock.lock();
        try {
            fetchResult = fetchAll();
        } finally {
            remoteRepoLock.unlock();
        }

        try {
            mergeFetched(fetchResult, mergeAuthor);
        } catch (GitAPIException | IOException | RuntimeException e) {
            reset(commitToRevert);
            try {
                updateFetchedBranches(fetchResult);
            } catch (GitAPIException | IOException | RuntimeException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw e;
        }
        updateFetchedBranches(fetchResult);
    }

    // A branch is configured by an administrator or checked by isValidRefName in forBranch; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private void mergeFetched(FetchResult fetchResult, UserInfo mergeAuthor) throws GitAPIException, IOException {
        var r = fetchResult.getAdvertisedRef(branch);
        if (r == null) {
            r = fetchResult.getAdvertisedRef(Constants.R_HEADS + branch);
        }
        if (r == null) {
            r = git().getRepository().findRef(branch);
        }

        if (r == null) {
            return;
        }

        var mergeResult = git().merge()
                .include(r.getObjectId())
                .setStrategy(MergeStrategy.RECURSIVE)
                .setCommit(false)
                .call();

        validateNonConflictingMerge(mergeResult);
        validateMergeConflict(mergeResult, true, branch, mergeAuthor);

        applyMergeCommit(mergeResult, getMergeMessage(r), mergeAuthor);
    }

    /**
     * Updates the local branches after a pull and leaves the branch of this repository checked out.
     *
     * <p>A branch that cannot be updated does not fail the pull.
     */
    private void updateFetchedBranches(FetchResult fetchResult) throws GitAPIException, IOException {
        try {
            doFastForward(fetchResult);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        returnToBranch();
    }

    /**
     * Checks out the branch of this repository again when the update of the fetched branches has left another one
     * checked out.
     *
     * <p>The commits, merges and resets that come after a pull go to the branch checked out. So HEAD returns to the
     * branch even when its files cannot be written, and the reset of a failed change never moves another branch.
     */
    private void returnToBranch() throws GitAPIException, IOException {
        var repository = git().getRepository();
        // The branch is absent when the Git server has deleted it.
        if (!branch.equals(repository.getBranch()) && localBranchExists(branch)) {
            repository.updateRef(Constants.HEAD).link(Constants.R_HEADS + branch);
            checkoutForced(branch);
        }
    }

    private void applyMergeCommit(MergeResult mergeResult,
                                  String mergeMessage,
                                  UserInfo mergeAuthor) throws GitAPIException {
        if (mergeResult.getMergeStatus() == MergeResult.MergeStatus.MERGED_NOT_COMMITTED) {
            git().commit()
                    .setMessage(mergeMessage)
                    .setNoVerify(noVerify)
                    .setCommitter(committerName(mergeAuthor), committerEmail(mergeAuthor))
                    .call();
        }
    }

    private void validateNonConflictingMerge(MergeResult mergeResult) throws IOException {
        log.debug("Merge result: {}", mergeResult);
        var status = mergeResult.getMergeStatus();
        if (!status.isSuccessful()) {
            if (status == MergeResult.MergeStatus.CONFLICTING) {
                // Conflicting merge result is processed in validateMergeConflict().
                return;
            }

            log.debug("Merge status: {}", mergeResult.getMergeStatus());
            throw new IOException("Cannot merge: " + StringUtils.trim(mergeResult.toString()));
        }
    }

    /**
     * Refuses a merge with conflicts that cannot be resolved automatically, and resolves the rest.
     *
     * <p>A conflict in an ignored file is resolved by the version of the branch merged into: OpenL Studio shows such a
     * file to no one, and never changes it.
     *
     * @return the workbooks resolved automatically, our version standing for the branch merged into when their
     * changes are merged into our branch
     */
    private List<MergedWorkbook> validateMergeConflict(MergeResult mergeResult,
                                                       boolean theirToOur,
                                                       String branchFrom,
                                                       UserInfo userInfo) throws GitAPIException, IOException {
        if (mergeResult.getMergeStatus() != MergeResult.MergeStatus.CONFLICTING) {
            return List.of();
        }
        var mergedCommits = mergeResult.getMergedCommits();
        var repository = git().getRepository();
        // Branches of unrelated histories have no commit in common
        var base = mergeResult.getBase();
        var baseCommit = base == null ? null : versionOf(base);

        // The first merged commit is ours when their changes are merged into our branch, the second one is theirs
        var firstId = mergedCommits.length > 0 ? mergedCommits[0] : null;
        var secondId = mergedCommits.length > 1 ? mergedCommits[1] : null;
        var ourId = theirToOur ? firstId : secondId;
        var theirId = theirToOur ? secondId : firstId;
        var ourCommit = ourId == null ? null : versionOf(ourId);
        var theirCommit = theirId == null ? null : versionOf(theirId);

        var conflictedFiles = new HashSet<>(mergeResult.getConflicts().keySet());
        conflictedFiles.removeAll(ignoredConflictsOf(mergeResult));
        Map<String, String> diffs = ourId != null && theirId != null && !conflictedFiles.isEmpty()
                ? diffConflictedFiles(repository, ourId, theirId, conflictedFiles)
                : new HashMap<>();
        var conflict = new MergeConflict(baseCommit, ourCommit, theirCommit, diffs);

        var toAutoResolve = new TreeMap<String, WorkbookDiffResult>(String.CASE_INSENSITIVE_ORDER);
        var allCanAutoResolve = collectAutoResolvable(conflictedFiles, conflict, toAutoResolve);

        if (!allCanAutoResolve) {
            // The resolution merges these workbooks: one that fails to merge stays listed, to be resolved by hand.
            keepMergeable(toAutoResolve, conflict);
            throw conflict.without(toAutoResolve.keySet()).toException(toAutoResolve);
        }
        // Every conflict is in a workbook that merges or in an ignored file: the merge resolves them all.
        resolveConflictsAutomatically(mergeResult, conflict, toAutoResolve, theirToOur, branchFrom, userInfo);
        return MergeConflictDetails.mergedWorkbooks(toAutoResolve);
    }

    /**
     * Stops a merge whose thread is interrupted.
     *
     * <p>A merge is asked before every step it can be stopped at: it has published nothing yet, so stopping it and
     * resetting the branch leaves the branch as the merge found it. The interrupt status is left as it is, for the
     * caller to tell a stopped merge from a failed one.
     *
     * @throws InterruptedIOException when the thread of the merge is interrupted
     */
    private static void stopIfInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("The merge is cancelled.");
        }
    }

    /**
     * Takes the lock of the repository for a merge. A merge waiting for it — behind another long merge — is stopped
     * by the interrupt of its thread: it has changed nothing yet.
     *
     * @throws InterruptedIOException when the thread of the merge is interrupted
     */
    private static void lockForMerge(Lock lock) throws InterruptedIOException {
        try {
            lock.lockInterruptibly();
        } catch (InterruptedException e) {
            // Never swallowed: the caller tells a stopped merge from a failed one by it.
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("The merge is cancelled.");
        }
    }

    /**
     * Leaves out of the workbooks to merge automatically those that fail to merge, such as one whose formula taken
     * from their version reads another workbook through a link our version numbers differently.
     *
     * @throws InterruptedIOException when the thread of the merge is interrupted
     */
    private void keepMergeable(Map<String, WorkbookDiffResult> toAutoResolve,
                               MergeConflict conflict) throws InterruptedIOException {
        var workbooks = toAutoResolve.entrySet().iterator();
        while (workbooks.hasNext()) {
            var workbook = workbooks.next();
            if (!merges(workbook.getKey(), workbook.getValue(), conflict)) {
                workbooks.remove();
            }
        }
    }

    /**
     * Tells whether a conflicted workbook merges automatically. The merged workbook is not kept.
     *
     * @throws InterruptedIOException when the thread of the merge is interrupted
     */
    private boolean merges(String workbook,
                           WorkbookDiffResult diffResult,
                           MergeConflict conflict) throws InterruptedIOException {
        // A workbook of a large project takes seconds to merge, so the merge can be stopped before each one.
        stopIfInterrupted();
        var ourCommit = conflict.ourCommit();
        var theirCommit = conflict.theirCommit();
        try (var our = parseHistory0(workbook, ourCommit, new ReadHistoryVisitor());
             var their = parseHistory0(workbook, theirCommit, new ReadHistoryVisitor())) {
            XlsWorkbookMerger.merge(our.getStream(), their.getStream(), diffResult, OutputStream.nullOutputStream());
            return true;
        } catch (Exception e) {
            // A merge cut off by the interrupt is a stopped merge, not a workbook that cannot be merged.
            stopIfInterrupted();
            log.warn("The conflicted workbook '{}' cannot be merged automatically.", workbook, e);
            return false;
        }
    }

    /**
     * Collects the conflicted workbooks whose differences can be merged automatically.
     *
     * @return true if every conflicted file can be resolved automatically
     * @throws InterruptedIOException when the thread of the merge is interrupted
     */
    private boolean collectAutoResolvable(Set<String> conflictedFiles,
                                          MergeConflict conflict,
                                          Map<String, WorkbookDiffResult> toAutoResolve) throws IOException {
        var allCanAutoResolve = true;
        for (String conflictedFile : conflictedFiles) {
            // A workbook of a large project takes seconds to compare, so the merge can be stopped before each one.
            stopIfInterrupted();
            var diffResult = diffConflictedWorkbook(conflictedFile, conflict);
            if (diffResult == null) {
                allCanAutoResolve = false;
            } else {
                toAutoResolve.put(conflictedFile, diffResult);
            }
        }
        return allCanAutoResolve;
    }

    /**
     * @return the differences of the conflicted files between the two commits, by the paths of the files
     */
    private Map<String, String> diffConflictedFiles(Repository repository,
                                                    ObjectId ourId,
                                                    ObjectId theirId,
                                                    Set<String> conflictedFiles) throws GitAPIException, IOException {
        var diffs = new HashMap<String, String>();
        AbstractTreeIterator ourTreeParser = prepareTreeParser(repository, ourId);
        AbstractTreeIterator theirTreeParser = prepareTreeParser(repository, theirId);

        List<DiffEntry> diff = git().diff()
                .setOldTree(theirTreeParser)
                .setNewTree(ourTreeParser)
                .setPathFilter(PathFilterGroup.createFromStrings(conflictedFiles))
                .call();

        for (DiffEntry entry : diff) {
            var outputStream = new ByteArrayOutputStream();
            try (var formatter = new DiffFormatter(outputStream)) {
                formatter.setRepository(repository);
                formatter.setQuotePaths(false);
                formatter.format(entry);
                String path = entry.getChangeType() == DiffEntry.ChangeType.DELETE ? entry.getOldPath()
                        : entry.getNewPath();
                var comparison = outputStream.toString(StandardCharsets.UTF_8);

                // JGit currently doesn't support switching off quoting symbols with code < 0x80, so we used
                // decode paths ourselves.
                comparison = replaceQuotedPath(comparison, "\n--- \"a/", entry.getOldPath());
                comparison = replaceQuotedPath(comparison, "\n+++ \"b/", entry.getNewPath());
                diffs.put(path, comparison);
            }
        }
        return diffs;
    }

    /**
     * Compares the base, our and their versions of a conflicted workbook.
     *
     * @return the differences, or {@code null} when the file cannot be resolved automatically
     * @throws MergeConflictException when the versions cannot be read or compared
     * @throws InterruptedIOException when the thread of the merge is interrupted while they are compared
     */
    private @Nullable WorkbookDiffResult diffConflictedWorkbook(String conflictedFile,
                                                                MergeConflict conflict) throws IOException {
        if (!FileTypeHelper.isExcelFile(conflictedFile)) {
            // skip non-excel resources
            return null;
        }
        var baseCommit = conflict.baseCommit();
        var ourCommit = conflict.ourCommit();
        var theirCommit = conflict.theirCommit();
        if (baseCommit == null || ourCommit == null || theirCommit == null) {
            // Without the three versions the workbooks cannot be compared
            return null;
        }
        FileItem baseConflictedFile = null;
        FileItem ourConflictedFile = null;
        FileItem theirConflictedFile = null;
        try {
            baseConflictedFile = parseHistory0(conflictedFile, baseCommit, new ReadHistoryVisitor());
            ourConflictedFile = parseHistory0(conflictedFile, ourCommit, new ReadHistoryVisitor());
            theirConflictedFile = parseHistory0(conflictedFile,
                    theirCommit,
                    new ReadHistoryVisitor());
            if (baseConflictedFile == null || ourConflictedFile == null || theirConflictedFile == null) {
                return null;
            }
            try (XlsWorkbookMerger workbookMerger = XlsWorkbookMerger.create(baseConflictedFile.getStream(),
                    ourConflictedFile.getStream(),
                    theirConflictedFile.getStream())) {
                var diffResult = workbookMerger.getDiffResult();
                return diffResult.hasConflicts() ? null : diffResult;
            }
        } catch (Exception e) {
            // A read cut off by the interrupt is a stopped merge, not a workbook that cannot be merged.
            stopIfInterrupted();
            log.warn("The versions of the conflicted workbook '{}' cannot be compared.", conflictedFile, e);
            throw conflict.toException(null);
        } finally {
            IOUtils.closeQuietly(baseConflictedFile);
            IOUtils.closeQuietly(ourConflictedFile);
            IOUtils.closeQuietly(theirConflictedFile);
        }
    }

    /**
     * Merges the conflicted workbooks and keeps the version of the branch merged into of the conflicted ignored files.
     */
    private void resolveConflictsAutomatically(MergeResult mergeResult,
                                               MergeConflict conflict,
                                               Map<String, WorkbookDiffResult> toAutoResolve,
                                               boolean theirToOur,
                                               String branchFrom,
                                               UserInfo userInfo) throws IOException {
        String ourBranch;
        String theirBranch;
        if (theirToOur) {
            ourBranch = branch;
            theirBranch = branchFrom;
        } else {
            ourBranch = branchFrom;
            theirBranch = branch;
        }
        var ignored = ignoredConflictsOf(mergeResult);
        try {
            var conflictResolveData = autoResolveConflicts(toAutoResolve,
                    ignored,
                    conflict.ourCommit(),
                    ourBranch,
                    conflict.theirCommit(),
                    theirBranch);
            resolveConflict(mergeResult, conflictResolveData, userInfo);
        } catch (Exception e) {
            // A merge stopped while the workbooks were merged is no conflict.
            stopIfInterrupted();
            if (toAutoResolve.isEmpty()) {
                // Only ignored files conflict, which no one resolves: the merge fails instead of asking for nothing.
                throw new IOException("The conflicts in the ignored files %s cannot be resolved.".formatted(ignored),
                        e);
            }
            // The workbooks stay in the conflict, to be resolved as any other conflicted file.
            log.warn("The conflicted workbooks {} cannot be merged automatically.", toAutoResolve.keySet(), e);
            throw conflict.toException(null);
        }
    }

    /**
     * The commits of a conflicting merge and the differences of its conflicted files.
     */
    private record MergeConflict(@Nullable String baseCommit,
                                 @Nullable String ourCommit,
                                 @Nullable String theirCommit,
                                 Map<String, String> diffs) {

        /**
         * The conflict without the workbooks the merge resolves by itself.
         */
        MergeConflict without(Set<String> workbooks) {
            var rest = new HashMap<>(diffs);
            rest.keySet().removeAll(workbooks);
            return new MergeConflict(baseCommit, ourCommit, theirCommit, rest);
        }

        MergeConflictException toException(@Nullable Map<String, WorkbookDiffResult> toAutoResolve) {
            return new MergeConflictException(MergeConflictDetails.builder()
                    .diffs(diffs)
                    .baseCommit(baseCommit)
                    .yourCommit(ourCommit)
                    .theirCommit(theirCommit)
                    .toAutoResolve(toAutoResolve)
                    .build());
        }
    }

    private ConflictResolveData autoResolveConflicts(Map<String, WorkbookDiffResult> toAutoResolve,
                                                     Collection<String> ignored,
                                                     String ourCommit,
                                                     String ourBranch,
                                                     String theirCommit,
                                                     String theirBranch) throws IOException {
        var autoResolved = new ArrayList<FileItem>();
        var sb = new StringBuilder("Merge commit with ").append(theirCommit)
                .append("\n\n Automatically resolved conflicts:");
        // An ignored file keeps the version of the branch merged into, which resolveConflict() writes.
        ignored.forEach(file -> sb.append("\n\t").append(file).append(" (").append(branch).append(')'));
        var output = new ByteArrayOutputStream();
        BiConsumer<String, String> appendSheetMergeLog = (sheetName, branchName) -> {
            sb.append("\n\t\t").append(sheetName);
            if (branchName != null) {
                sb.append(" (").append(branchName).append(')');
            }
        };
        for (var entry : toAutoResolve.entrySet()) {
            // Nothing is written until every workbook is merged, so the merge can be stopped before each one.
            stopIfInterrupted();
            var conflictedFile = entry.getKey();
            var diffResult = entry.getValue();
            output.reset();
            sb.append("\n\t").append(conflictedFile);
            var sheetDiffResult = diffResult.sheetDiffResult();
            var ourConflictedFile = parseHistory0(conflictedFile, ourCommit, new ReadHistoryVisitor());
            for (String sheetName : sheetDiffResult.getDiffSheets(DiffStatus.OUR)) {
                appendSheetMergeLog.accept(sheetName, ourBranch);
            }

            var theirConflictedFile = parseHistory0(conflictedFile,
                    theirCommit,
                    new ReadHistoryVisitor());
            for (String sheetName : sheetDiffResult.getDiffSheets(DiffStatus.THEIR)) {
                appendSheetMergeLog.accept(sheetName, theirBranch);
            }
            for (String sheetName : sheetDiffResult.getDiffSheets(DiffStatus.MERGED)) {
                appendSheetMergeLog.accept(sheetName, ourBranch + ", " + theirBranch);
            }
            XlsWorkbookMerger.merge(ourConflictedFile.getStream(), theirConflictedFile.getStream(), diffResult, output);
            autoResolved.add(new FileItem(conflictedFile, new ByteArrayInputStream(output.toByteArray())));
        }
        return new ConflictResolveData(theirCommit, autoResolved, sb.toString());
    }

    private static AbstractTreeIterator prepareTreeParser(Repository repository, ObjectId objectId) throws IOException {
        // from the commit we can build the tree which allows us to construct the TreeParser
        // noinspection Duplicates
        try (var walk = new RevWalk(repository)) {
            var commit = walk.parseCommit(objectId);
            var tree = walk.parseTree(commit.getTree().getId());

            var treeParser = new CanonicalTreeParser();
            try (var reader = repository.newObjectReader()) {
                treeParser.reset(reader, tree.getId());
            }

            walk.dispose();

            return treeParser;
        }
    }

    private FetchResult fetchAll() throws GitAPIException {
        var fetchCommand = git().fetch();
        fetchCommand.setTagOpt(TagOpt.FETCH_TAGS);
        var credentials = getCredentialsProvider(GitActionType.FETCH_ALL);
        if (credentials != null) {
            fetchCommand.setCredentialsProvider(credentials);
        }
        fetchCommand.setRefSpecs(new RefSpec().setSourceDestination(Constants.R_HEADS + "*",
                Constants.R_REMOTES + Constants.DEFAULT_REMOTE_NAME + "/*"));
        fetchCommand.setRemoveDeletedRefs(true);
        fetchCommand.setTimeout(connectionTimeout);
        var result = fetchCommand.call();
        successAuthentication(GitActionType.FETCH_ALL);
        forgetFetchedTags(result);
        return result;
    }

    /**
     * Forgets the versions read from the tags when the fetch has changed a tag.
     */
    private void forgetFetchedTags(FetchResult result) {
        var tagChanged = result.getTrackingRefUpdates()
                .stream()
                .anyMatch(update -> update.getLocalName().startsWith(Constants.R_TAGS)
                        && update.getResult() != RefUpdate.Result.NO_CHANGE);
        if (tagChanged) {
            tagNames.forget();
        }
    }

    // A branch is configured by an administrator or checked by isValidRefName in forBranch; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private void push() throws GitAPIException, IOException {
        if (!remote) {
            return;
        }

        remoteRepoLock.lock();
        try {
            PushCommand push;

            if (git().getRepository().findRef(branch) != null) {
                push = git().push().setPushTags().add(branch).setTimeout(connectionTimeout);
            } else if (git().getRepository().findRef(baseBranch) == null) {
                git().getRepository().updateRef(baseBranch);
                git().branchCreate().setName(baseBranch).setForce(true).call();
                push = git().push().setPushTags().add(baseBranch).setTimeout(connectionTimeout);
            } else {
                throw new IOException("Cannot find branch '%s'".formatted(branch));
            }

            var credentials = getCredentialsProvider(GitActionType.PUSH);
            if (credentials != null) {
                push.setCredentialsProvider(credentials);
            }

            Iterable<PushResult> results;
            try {
                results = push.call();
            } catch (TransportException e) {
                if (isRefused(e)) {
                    log.debug("The push was refused.", e);
                    throw new IOException("The Git server refused the changes. " + refusedMessage(login));
                }
                throw e;
            }
            successAuthentication(GitActionType.PUSH);
            validatePushResults(results);
        } finally {
            remoteRepoLock.unlock();
        }
    }

    /**
     * Whether the Git server refused a write for the account it was made with: the account may read the repository,
     * but not write to it, or its password is wrong.
     */
    static boolean isRefused(Exception e) {
        var message = Objects.requireNonNullElse(e.getMessage(), "").toLowerCase(Locale.ROOT);
        return message.contains("not authorized") || message.contains("not permitted")
                || message.contains("authentication is required")
                || REFUSED_STATUS.matcher(URL.matcher(message).replaceAll(" ")).find();
    }

    /** Why the Git server refuses a write for the account set for the repository, of the given login if any. */
    static String refusedMessage(@Nullable String login) {
        var account = StringUtils.isBlank(login) ? "the account set for the repository" : "the user '%s'".formatted(login);
        return "It does not let %s write to the repository: check the password and the access of the user."
                .formatted(account);
    }

    /**
     * Checks that the account set for a remote repository may write to it, as a push does. The Git server is asked for
     * what a push may change, which it answers only to an account that may write; nothing is sent. A repository that
     * is only read, such as the one OpenL Rule Services deploy from, is checked by {@link #validateConnection()} alone.
     *
     * @throws IOException when the server does not let the account write, or cannot be reached
     */
    @Override
    public void validateWriteAccess() throws IOException {
        validateConnection();
        if (!remote) {
            return;
        }
        try (var transport = Transport.open(git().getRepository(), Constants.DEFAULT_REMOTE_NAME)) {
            if (credentialsProvider != null) {
                transport.setCredentialsProvider(credentialsProvider);
            }
            transport.setTimeout(connectionTimeout);
            try (var ignored = transport.openPush()) {
                // the server lets the account write
            }
        } catch (org.eclipse.jgit.errors.TransportException e) {
            if (isRefused(e)) {
                log.debug("The Git server refused to let the account write.", e);
                throw new IOException("The Git server refused the access. " + refusedMessage(login));
            }
            throw new IOException(e.getMessage(), e);
        } catch (URISyntaxException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private void validatePushResults(Iterable<PushResult> results) throws IOException {
        for (PushResult result : results) {
            log.debug(result.getMessages());

            Collection<RemoteRefUpdate> remoteUpdates = result.getRemoteUpdates();
            for (RemoteRefUpdate remoteUpdate : remoteUpdates) {
                var status = remoteUpdate.getStatus();
                if (isChangedMeanwhile(status, remoteUpdate.getMessage())) {
                    throw new IOException("""
                            The branch was changed on the Git server meanwhile, so the changes were not sent. \
                            Try again: the changes of the server are taken first.""");
                }
                switch (status) {
                    case OK, UP_TO_DATE, NON_EXISTING -> { /* Successful operation. Continue. */ }
                    case REJECTED_NODELETE -> throw new IOException(
                            "Remote ref update was rejected, because remote side does not support/allow deleting refs.");
                    case REJECTED_OTHER_REASON -> {
                        var message = remoteUpdate.getMessage();
                        if ("pre-receive hook declined".equals(message)) {
                            message = "Remote git server rejected your commit because of pre-receive hook. Details:\n" + result
                                    .getMessages();
                        }
                        throw new IOException(message);
                    }
                    case AWAITING_REPORT -> throw new IOException(
                            "Push process is awaiting update report from remote repository. This is a temporary state or state after critical error in push process.");
                    default -> throw new IOException(
                            "Push process returned with status " + status + " and message " + remoteUpdate
                                    .getMessage());
                }
            }
        }
    }

    /**
     * Whether a push was refused because the branch on the Git server moved after it was fetched, such as when
     * another OpenL Studio pushed to it first. A Git server tells it either by the status of the update or, when the
     * branch moves while the push is taken, by the reason it gives. A branch the server cannot lock for another
     * reason, such as a denied permission, is not one.
     */
    static boolean isChangedMeanwhile(RemoteRefUpdate.Status status, @Nullable String message) {
        return switch (status) {
            case REJECTED_NONFASTFORWARD, REJECTED_REMOTE_CHANGED -> true;
            case REJECTED_OTHER_REASON -> message != null && (message.contains("incorrect old value")
                    || message.contains("but expected") || message.contains("reference already exists"));
            default -> false;
        };
    }

    private <T> T iterate(String path, WalkCommand<T> command) throws IOException {
        var readLock = repositoryLock.readLock();
        log.debug("iterate(): lock");
        readLock.lock();
        try {
            initLfsCredentials();

            var repository = git().getRepository();
            if (isEmpty()) {
                return command.apply(repository, null, path);
            }
            return iterateBranch(repository, path, command);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            readLock.unlock();
            log.debug("iterate(): unlock");
        }
    }

    /**
     * Applies the command to the folder at the path in the latest commit of the branch.
     * <p>
     * The command gets no walk when the branch has no commit or the folder is absent.
     */
    private <T> T iterateBranch(Repository repository, String path, WalkCommand<T> command) throws IOException,
            GitAPIException {
        try (var walk = new RevWalk(repository)) {
            var branchId = resolveBranchId();
            if (branchId == null) {
                return command.apply(repository, null, path);
            }
            var commit = walk.parseCommit(branchId);
            var tree = commit.getTree();

            // Create TreeWalk for root folder
            try (TreeWalk rootWalk = buildTreeWalk(repository, path, tree)) {
                return command.apply(repository, rootWalk, path);
            } catch (FileNotFoundException e) {
                return command.apply(repository, null, path);
            }
        }
    }

    /**
     * Visits the revisions of the path, newest first: those that change it, and the technical ones when asked for.
     *
     * <p>A folder, such as a project, stands on the head of the branch, so its history always visits the head, as a
     * technical revision when it leaves the folder unchanged. The history of a file visits only its changes.
     */
    private <T> T iterateHistory(String name,
                                 HistoryVisitor<T> historyVisitor,
                                 String globalFilter,
                                 boolean techRevs,
                                 Pageable page) throws IOException {
        var readLock = repositoryLock.readLock();
        log.debug("iterateHistory(): lock");
        readLock.lock();
        try {
            initLfsCredentials();

            // A branch another user has deleted has no history
            var branchId = isEmpty() ? null : resolveBranchId();
            if (branchId == null) {
                return historyVisitor.getResult();
            }

            var totalProcessed = 0;
            var processed = 0;
            var skip = -1;
            var maxCount = Integer.MAX_VALUE;
            if (!page.isUnpaged()) {
                skip = page.getOffset();
                maxCount = page.getPageSize();
            }
            try (var or = git().getRepository().newObjectReader();
                 var walk = headersWalk(or);
                 var history = new RevWalk(or)) {
                // We cannot use git().log().addPath(path) because jgit has some issues for some scenarios when merging
                // commits so some history elements aren't shown. So we iterate all commits and filter them out ourselves.
                history.setRevFilter(buildGlobalRevisionFilter(globalFilter));
                history.markStart(history.parseCommit(branchId));
                var iterator = new DescendantsFirstCommits(history.iterator());
                var tw = createTreeWalk(or, name, protectedFiles);
                var head = !techRevs && isFolder(walk, name, branchId) ? branchId : null;

                var stop = false;
                while (!stop && processed < maxCount && iterator.hasNext()) {
                    var commit = iterator.next();
                    var hasChanges = hasChangesInPath(tw, walk, commit);
                    var listed = techRevs || hasChanges || commit.equals(head);
                    if (listed) {
                        totalProcessed++;
                    }
                    if (listed && totalProcessed > skip) {
                        stop = historyVisitor.visit(name, commit, versionOf(commit));
                        historyVisitor.getLastVisited().setTechnicalRevision(!hasChanges);
                        processed++;
                    }
                }
            }

            return historyVisitor.getResult();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            readLock.unlock();
            log.debug("iterateHistory(): unlock");
        }
    }

    /**
     * Whether the version holds the path as a folder, such as a project. The folder may be deleted since: the version
     * is what tells, not the work tree.
     */
    private boolean isFolderOfVersion(String path, String version) throws IOException {
        var commit = commitOfVersion(version);
        if (commit == null) {
            return false;
        }
        try (var walk = new RevWalk(git().getRepository())) {
            return isFolder(walk, path, commit);
        }
    }

    /** Whether the commit holds the path as a folder, such as a project; a deleted project is none. */
    private static boolean isFolder(RevWalk walk, String path, ObjectId commit) throws IOException {
        var spelled = spelled(path);
        if (spelled.isEmpty()) {
            return true;
        }
        var tree = walk.parseCommit(commit).getTree();
        try (var tw = TreeWalk.forPath(walk.getObjectReader(), spelled, tree)) {
            return tw != null && tw.getFileMode(0) == FileMode.TREE;
        }
    }

    /** The path as a path filter spells it: without a slash at the end. */
    private static String spelled(String path) {
        return PathFilter.create(path).getPath();
    }

    private RevFilter buildGlobalRevisionFilter(String globalFilter) {
        if (globalFilter == null || globalFilter.isBlank()) {
            return RevFilter.ALL;
        }
        globalFilter = safeEscapeFilter(globalFilter.trim());
        RevFilter idFilter;
        if (SubStringRevFilter.safe(globalFilter)) {
            idFilter = new SubStringIdRevFilter(globalFilter);
        } else {
            idFilter = new PatternIdRevFilter(globalFilter);
        }
        return OrRevFilter.create(
                Arrays.asList(AuthorRevFilter.create(globalFilter), MessageRevFilter.create(globalFilter), idFilter));
    }

    private String safeEscapeFilter(String globalFilter) {
        if (SubStringRevFilter.safe(globalFilter)) {
            // in this case JGit uses substring filter, so nothing to escape
            return globalFilter;
        }
        // in this case JGit uses Pattern filter, so let's validate if filter can be compiled, and escape it if not
        try {
            Pattern.compile(globalFilter).matcher("");
            return globalFilter;
        } catch (PatternSyntaxException e) {
            log.debug(e.getMessage(), e);
            return Pattern.quote(globalFilter);
        }
    }

    private <T> T parseHistory(String name, String version, HistoryVisitor<T> historyVisitor) throws IOException {
        var readLock = repositoryLock.readLock();
        log.debug("parseHistory(): lock");
        readLock.lock();
        try {
            initLfsCredentials();

            return parseHistory0(name, version, historyVisitor);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            readLock.unlock();
            log.debug("parseHistory(): unlock");
        }
    }

    private <T> T parseHistory0(String name, String version, HistoryVisitor<T> historyVisitor) throws IOException {
        if (isEmpty()) {
            return historyVisitor.getResult();
        }
        var commitId = commitOfVersion(version);
        if (commitId == null) {
            log.warn("Cannot find commit for version {}", version);
            return historyVisitor.getResult();
        }
        return parseHistory0(name, commitId, historyVisitor);
    }

    /**
     * Visits the path at the commit.
     */
    private <T> T parseHistory0(String name, ObjectId commitId, HistoryVisitor<T> historyVisitor) throws IOException {
        try (var walk = new RevWalk(git().getRepository())) {
            var commit = walk.parseCommit(commitId);
            // The visitors of a single commit take no version
            historyVisitor.visit(name, commit, commit.getName());
            return historyVisitor.getResult();
        } catch (MissingObjectException e) {
            log.error("", e);
            return null;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    /**
     * Reset work dir and index.
     */
    private void reset() {
        reset(null);
    }

    /**
     * Reset work dir, index and discard commit. if {@code commitToDiscard} is null, then just reset work dir and index.
     *
     * @param commitToDiscard if null, commit will not be discarded. If not null, commit with that id will be discarded.
     */
    private void reset(String commitToDiscard) {
        try {
            var fullBranch = git().getRepository().getFullBranch();
            if (ObjectId.isId(fullBranch)) {
                // Detached HEAD. Just checkout to current branch and reset working dir.
                log.debug("Found detached HEAD: {}.", fullBranch);
                checkoutForced(branch);
            } else {
                var resetCommand = git().reset().setMode(ResetCommand.ResetType.HARD);
                // If commit is not merged to our branch, it's detached - in this case no need to reset commit tree.
                if (commitToDiscard != null && isCommitMerged(commitToDiscard)) {
                    log.debug("Discard commit: {}.", commitToDiscard);
                    resetCommand.setRef(commitToDiscard + "^");
                }
                callReset(resetCommand);
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
    }

    /**
     * Calls the reset command. When the reset fails on a corrupted index file, the file is deleted and the reset is
     * called again.
     */
    private void callReset(ResetCommand resetCommand) throws GitAPIException, IOException {
        try {
            resetCommand.call();
        } catch (JGitInternalException e) {
            if (isIndexCorrupted()) {
                log.error("git index file is corrupted and will be deleted", e);
                deleteIndexFile();
                resetCommand.call();
            } else {
                log.error(e.getMessage(), e);
            }
        }
    }

    private boolean isIndexCorrupted() throws IOException {
        var repository = git().getRepository();
        try {
            new DirCache(repository.getIndexFile(), repository.getFS()).read();
            return false;
        } catch (CorruptObjectException e) {
            return true;
        }
    }

    private void deleteIndexFile() {
        var indexFile = git().getRepository().getIndexFile();
        try {
            Files.deleteIfExists(indexFile.toPath());
        } catch (IOException e) {
            log.warn("Cannot delete corrupted index file {}.", indexFile, e);
        }
    }

    /**
     * Puts the branch back to the commit a merge started from.
     *
     * <p>The reset runs whether or not the thread is interrupted: a merge is stopped by interrupting its thread, and
     * the work tree is written through channels an interrupt would close halfway. The interrupt status is given back
     * afterwards.
     */
    private void resetToCommit(String refToResetTo) {
        var interrupted = Thread.interrupted();
        try {
            if (refToResetTo != null) {
                git().reset().setMode(ResetCommand.ResetType.HARD).setRef(refToResetTo).call();
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // The branch is configured or checked by isValidRefName, a base version is checked too; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private void checkoutForcedOrReset(String branch) throws IOException, GitAPIException {
        if (git().getRepository().resolve(branch) == null && branch.equals(this.branch)) {
            checkoutUnbornBranch(branch);
        } else if (isEmpty()) {
            reset();
        } else {
            checkoutForced(branch);
        }
    }

    private void checkoutUnbornBranch(String branch) throws GitAPIException, IOException {
        var repository = git().getRepository();
        if (!branch.equals(repository.getBranch())) {
            git().checkout().setName(branch).setOrphan(true).call();
        }

        var dirCache = repository.lockDirCache();
        try {
            dirCache.clear();
            dirCache.write();
            if (!dirCache.commit()) {
                throw new IOException("Cannot clear the index before creating branch '%s'.".formatted(branch));
            }
        } finally {
            // A failed write leaves no lock behind that would refuse every later change; a committed index has none
            dirCache.unlock();
        }
        git().clean().setCleanDirectories(true).setForce(true).setIgnore(false).call();
    }

    /**
     * Checks out the branch or the revision and discards the changes of the work tree.
     *
     * <p>Git cannot replace a file by a folder of the same name, or a folder by a file, when the work tree is left at
     * another revision. All files of the repository are written anew then.
     */
    private void checkoutForced(String branch) throws GitAPIException, IOException {
        try {
            git().checkout().setName(branch).setForced(true).call();
        } catch (CheckoutConflictException | JGitInternalException e) {
            if (!hasFileFolderConflict(branch)) {
                throw e;
            }
            log.warn("Cannot check out '{}' over the current work tree, its files are written anew.", branch, e);
            removeTrackedFiles();
            git().checkout().setName(branch).setForced(true).call();
        }
    }

    /** Whether a file of the work tree has the name of a folder of the branch, or a folder has the name of a file. */
    private boolean hasFileFolderConflict(String branch) throws IOException {
        var repository = git().getRepository();
        try (var walk = new NameConflictTreeWalk(repository)) {
            walk.addTree(repository.resolve(branch + "^{tree}"));
            walk.addTree(new FileTreeIterator(repository));
            while (walk.next()) {
                if (walk.isDirectoryFileConflict()) {
                    return true;
                }
                if (walk.isSubtree()) {
                    walk.enterSubtree();
                }
            }
        }
        return false;
    }

    /** Removes the files of the index from the work tree and from the index. The other files stay. */
    private void removeTrackedFiles() throws IOException {
        var repository = git().getRepository();
        var dirCache = repository.lockDirCache();
        try {
            // No tree to check out: every file of the index is removed
            var checkout = new DirCacheCheckout(repository, dirCache, null);
            checkout.setFailOnConflict(false);
            checkout.checkout();
        } finally {
            dirCache.unlock();
        }
    }

    // A branch is configured by an administrator or checked by isValidRefName in forBranch; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private boolean isCommitMerged(String commitId) throws IOException {
        var repository = git().getRepository();
        try (var revWalk = new RevWalk(repository)) {
            var branchHead = revWalk.parseCommit(repository.resolve(Constants.R_HEADS + branch));
            var otherHead = revWalk.parseCommit(repository.resolve(commitId));
            return revWalk.isMergedInto(otherHead, branchHead);
        }
    }

    private String getNextTagId() throws GitAPIException {
        List<Ref> call = git().tagList().call();
        var maxId = 0L;
        for (Ref tagRef : call) {
            String tagName = Repository.shortenRefName(tagRef.getName());
            if (tagName.startsWith(tagPrefix)) {
                int num;
                try {
                    num = Integer.parseInt(tagName.substring(tagPrefix.length()));
                } catch (NumberFormatException e) {
                    log.debug("Tag '{}' is skipped because it does not contain version number", tagName);
                    continue;
                }
                if (num > maxId) {
                    maxId = num;
                }
            }
        }

        return String.valueOf(maxId + 1);
    }

    /**
     * The version of the commit: the name of its tag, or its id when it has none.
     */
    String versionOf(Git git, ObjectId commit) throws GitAPIException, IOException {
        return tagNames.of(git, commit);
    }

    private String versionOf(ObjectId commit) throws GitAPIException, IOException {
        return versionOf(git(), commit);
    }

    /**
     * The latest commit, from the given one back, that changes the path: the revision a file stands on, and the one
     * that tells who changed a project last. A technical revision, a commit that changes only the ignored files of a
     * folder and the protected files of its project, does not count.
     */
    @Nullable RevCommit findFirstCommit(Git git, ObjectId startCommit, String path) throws IOException {
        return findLatestChange(git, startCommit, path, protectedFiles);
    }

    /**
     * Goes on with a walk that finds the latest commit changing each of the paths, until the latest change of the
     * wanted path is found or the history ends. A technical revision does not count.
     *
     * <p>The walk weighs every commit for all the paths, so it finds the latest changes of other paths on its way.
     * It stops as soon as the wanted path is found, and the next call goes on from where it stopped: the history is
     * read no deeper than the deepest path wanted.
     *
     * @param frontier the commits the walk goes on from, the commit it starts from at first. The call leaves in it the
     *                 commits to go on from next time, and leaves it empty when the history ends
     * @param paths    the paths whose latest change is not found yet; the wanted path is one of them
     * @return the latest changes found by this call, by path
     */
    Map<String, RevCommit> findFirstCommits(Git git,
                                            Set<ObjectId> frontier,
                                            Collection<String> paths,
                                            String wanted) throws IOException {
        return findLatestChanges(git, frontier, paths, protectedFiles, wanted);
    }

    /**
     * The latest commit, from the given one back, that changes any file of the path but the ignored ones, the
     * protected files included. A save based on a commit that lacks it is merged, so that the protected files a save
     * writes as the user read them do not replace a later change of them, such as a version bump in {@code pom.xml}.
     */
    private @Nullable RevCommit findLatestChange(Git git, ObjectId startCommit, String path) throws IOException {
        return findLatestChange(git, startCommit, path, PathPatterns.NONE);
    }

    /**
     * The latest commit, from the given one back, that changes the path.
     *
     * @param technical the protected files whose changes do not count, besides the ignored files
     */
    private @Nullable RevCommit findLatestChange(Git git,
                                                 ObjectId startCommit,
                                                 String path,
                                                 PathPatterns technical) throws IOException {
        var frontier = new HashSet<ObjectId>();
        frontier.add(startCommit);
        return findLatestChanges(git, frontier, Set.of(path), technical, path).get(path);
    }

    /**
     * The latest commit, from the frontier back, that changes each of the paths, found in one walk over the history.
     *
     * <p>On return the frontier holds the commits a later call goes on from to find the paths not found yet, and it is
     * empty once the history ends. A commit weighed is not weighed again; only clock skew across two calls may bring
     * one back, weighed with the same result.
     *
     * @param technical the protected files whose changes do not count, besides the ignored files
     * @param wanted    the path whose latest change ends the walk
     */
    private Map<String, RevCommit> findLatestChanges(Git git,
                                                     Set<ObjectId> frontier,
                                                     Collection<String> paths,
                                                     PathPatterns technical,
                                                     String wanted) throws IOException {
        // We cannot use git.log().addPath(path) because jgit has some issues for some scenarios when merging commits so
        // some history elements aren't shown. So we iterate all commits and filter them out ourselves.
        try (var or = git.getRepository().newObjectReader();
             var walk = headersWalk(or);
             var history = new RevWalk(or)) {
            var changes = new LatestChanges(or, walk, paths, technical, wanted);
            for (var commit : frontier) {
                history.markStart(history.parseCommit(commit));
            }
            var weighed = history.newFlag("weighed");
            var commits = new DescendantsFirstCommits(history.iterator());
            while (changes.isPending() && commits.hasNext()) {
                var commit = commits.next();
                changes.weigh(commit);
                commit.add(weighed);
                frontier.remove(commit);
                for (var parent : commit.getParents()) {
                    // A parent weighed before its child, as clock skew may order them, stays out
                    if (!parent.has(weighed)) {
                        frontier.add(parent.copy());
                    }
                }
            }
            if (changes.isPending()) {
                // The history has ended
                frontier.clear();
            }
            return changes.commitsOf(paths);
        }
    }

    /**
     * The latest changes of several paths, weighed commit by commit from the newest one back.
     *
     * <p>A path is known by its spelling in a path filter: without a slash at the end.
     */
    private final class LatestChanges {
        private final ObjectReader reader;
        private final RevWalk walk;
        private final PathPatterns technical;
        /** The path whose latest change ends the walk. */
        private final String wanted;
        /** The paths whose latest change is not found yet. */
        private final Set<String> pending = new HashSet<>();
        /** The walk over the changes of each pending path, made when a commit first touches the path. */
        private final Map<String, TreeWalk> pathWalks = new HashMap<>();
        private final Map<String, RevCommit> found = new HashMap<>();
        /** The walk over the pending paths that differ between a commit and its parents. */
        private final TreeWalk touched;
        /** The folders that hold a pending path. */
        private final Set<String> ancestors = new HashSet<>();
        private boolean filterStale = true;

        /**
         * @param walk the walk to find the commit the parents of a merge parted at
         */
        private LatestChanges(ObjectReader reader,
                              RevWalk walk,
                              Collection<String> paths,
                              PathPatterns technical,
                              String wanted) {
            this.reader = reader;
            this.walk = walk;
            this.technical = technical;
            this.wanted = spelled(wanted);
            for (var path : paths) {
                pending.add(spelled(path));
            }
            touched = new TreeWalk(reader);
            touched.setRecursive(false);
        }

        /**
         * Whether the walk goes on: the latest change of the wanted path is not found yet.
         */
        private boolean isPending() {
            return pending.contains(wanted);
        }

        /**
         * The latest changes found, by the paths as they were asked for.
         */
        private Map<String, RevCommit> commitsOf(Collection<String> paths) {
            var result = new HashMap<String, RevCommit>();
            for (var path : paths) {
                var commit = found.get(spelled(path));
                if (commit != null) {
                    result.put(path, commit);
                }
            }
            return result;
        }

        /**
         * Takes the commit as the latest change of each pending path it changes.
         */
        private void weigh(RevCommit commit) throws IOException {
            for (var path : touchedBy(commit)) {
                var pathWalk = pathWalks.computeIfAbsent(path, key -> createTreeWalk(reader, key, technical));
                if (hasChangesInPath(pathWalk, walk, commit)) {
                    found.put(path, commit);
                    pending.remove(path);
                    pathWalks.remove(path);
                    filterStale = true;
                }
            }
        }

        /**
         * The pending paths whose object differs between the commit and any of its parents. Only they can be changed
         * by the commit, and comparing the objects is cheap: the trees that are the same are not entered.
         */
        private List<String> touchedBy(RevCommit commit) throws IOException {
            if (filterStale) {
                updateFilter();
            }
            touched.reset(getTreesToCompare(commit));
            var result = new ArrayList<String>();
            while (touched.next()) {
                var path = touched.getPathString();
                if (pending.contains(path)) {
                    result.add(path);
                }
                if (touched.isSubtree() && ancestors.contains(path)) {
                    touched.enterSubtree();
                }
            }
            return result;
        }

        private void updateFilter() {
            touched.setFilter(AndTreeFilter.create(PathFilterGroup.createFromStrings(pending),
                    TreeFilter.ANY_DIFF));
            ancestors.clear();
            pending.forEach(path -> addAncestors(path, ancestors));
            filterStale = false;
        }
    }

    /**
     * Whether the commit changes the path of the tree walk.
     *
     * <p>A merge commit that keeps the path of one of its parents changes it only when the path differs from the commit
     * the parents parted at, or when a commit since then changed it.
     *
     * @param walk the walk to find the commit the parents parted at; it is reset, so it must serve no other walk
     */
    private boolean hasChangesInPath(TreeWalk tw, RevWalk walk, RevCommit commit) throws IOException {
        var parents = commit.getParents();
        var parentsNum = parents.length;

        tw.reset(getTreesToCompare(commit));

        if (parentsNum == 0) {
            // Path is changed but there are no parents. It's a first commit.
            return tw.next();
        }
        var changes = findChangedParents(tw, parentsNum);

        if (parentsNum == 1) {
            return !changes.isEmpty();
        }
        if (changes.size() == parentsNum) {
            // Merge commit is modified comparing to both parents. Definitely we must show it in history.
            return true;
        }
        if (changes.isEmpty()) {
            return false;
        }
        // Merge commit is same as one of the parents for inspecting path.
        // It can be in two cases:
        // 1) it's a merge commit with overwriting changes of a user (ours or theirs).
        // 2) merge commit doesn't introduce anything related to our path (merged changes are for other
        // paths not related to the path interesting to us).

        // Find a common parent for commits that were merged.
        // Then we compare it to each commit that changed the project in question.
        // If there is a difference between commits, then it should be displayed.
        var mergeBase = mergeBases.of(walk, commit);
        return mergeBase != null && (differsFromMergeBase(tw, parents, changes, mergeBase.tree())
                || hasChangesSinceMergeBase(tw, walk.getObjectReader(), parents, changes, mergeBase.commit()));
    }

    /**
     * @return the indexes of the parents, comparing to which the path configured in the tree walk is changed
     */
    private static Set<Integer> findChangedParents(TreeWalk tw, int parentsNum) throws IOException {
        var changes = new HashSet<Integer>();
        while (tw.next()) {
            var currentMode = tw.getRawMode(parentsNum);
            for (var i = 0; i < parentsNum; i++) {
                var parentMode = tw.getRawMode(i);
                if (currentMode != parentMode || !tw.idEqual(i, parentsNum)) {
                    // Path configured in tw was changed
                    changes.add(i);
                }
            }
        }
        return changes;
    }

    private static boolean differsFromMergeBase(TreeWalk tw,
                                                RevCommit[] parents,
                                                Set<Integer> changes,
                                                ObjectId mergeBaseTree) throws IOException {
        for (int i : changes) {
            tw.reset(parents[i].getTree(), mergeBaseTree);
            if (tw.next() && !tw.idEqual(0, 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check if any commit from parent until merge base contains changes in the project. If contains (probably that
     * commit was reverted eventually), then it will be shown in history, so we must show our merge commit because it
     * contains the latest project state, and it differs from its parent.
     */
    private static boolean hasChangesSinceMergeBase(TreeWalk tw,
                                                    ObjectReader reader,
                                                    RevCommit[] parents,
                                                    Set<Integer> changes,
                                                    ObjectId mergeBase) throws IOException {
        for (int i : changes) {
            // A walk of its own reads the range alone: a walk that has read older commits would mark them all.
            try (var walk = headersWalk(reader)) {
                walk.markStart(walk.parseCommit(parents[i]));
                walk.markUninteresting(walk.parseCommit(mergeBase));
                for (var prevParentCommit = walk.next(); prevParentCommit != null; prevParentCommit = walk.next()) {
                    if (isChangedComparingToAllParents(tw, prevParentCommit)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * A walk that reads the parents, the tree and the time of the commits it meets, not their messages.
     */
    private static RevWalk headersWalk(ObjectReader reader) {
        var walk = new RevWalk(reader);
        walk.setRetainBody(false);
        return walk;
    }

    /**
     * A walk that reads the parents, the tree and the time of the commits it meets, not their messages, with a reader
     * of its own that closing it closes.
     */
    private static RevWalk headersWalk(Repository repository) {
        var walk = new RevWalk(repository);
        walk.setRetainBody(false);
        return walk;
    }

    private static boolean isChangedComparingToAllParents(TreeWalk tw, RevCommit commit) throws IOException {
        tw.reset(getTreesToCompare(commit));
        var parentCount = commit.getParentCount();
        var modified = 0;
        for (var j = 0; j < parentCount; j++) {
            if (tw.next() && !tw.idEqual(j, parentCount)) {
                // Path configured in tw was changed
                modified++;
            }
        }
        return modified > 0 && modified == parentCount;
    }

    private static ObjectId[] getTreesToCompare(RevCommit commit) {
        var parents = commit.getParents();
        var parentsNum = parents.length;

        ObjectId[] trees = new ObjectId[parentsNum + 1];
        for (var i = 0; i < parentsNum; i++) {
            trees[i] = parents[i].getTree();
        }
        // The last tree is a tree for inspecting commit.
        trees[parentsNum] = commit.getTree();

        return trees;
    }

    /**
     * A walk over the changes of the path, the technical files of a folder left out: the ignored files and the given
     * protected files of the project the folder is. A commit that changes only them changes nothing of the folder.
     *
     * @param technical the protected files whose changes do not count, besides the ignored files
     */
    private TreeWalk createTreeWalk(ObjectReader or, String path, PathPatterns technical) {
        var filter = PathFilter.create(path);
        // The cheap comparison of the object ids comes first: the patterns are matched only against what differs.
        var t = AndTreeFilter.create(new TreeFilter[]{PathFilterGroup.create(Set.of(filter)),
                TreeFilter.ANY_DIFF,
                new TechnicalFilesTreeFilter(ignoredPaths, technical, filter.getPath() + "/")});
        var tw = new TreeWalk(or);
        tw.setFilter(t);
        tw.setRecursive(t.shouldBeRecursive());
        return tw;
    }

    private void addTagToCommit(RevCommit commit, UserInfo mergeAuthor) throws GitAPIException, IOException {
        addTagToCommit(commit, commit.getId().getName(), mergeAuthor);
    }

    private void addTagToCommit(RevCommit commit, String commitToRevert, UserInfo mergeAuthor) throws GitAPIException,
            IOException {
        pull(commitToRevert, mergeAuthor);

        if (!tagPrefix.isEmpty()) {
            var tagName = tagPrefix + getNextTagId();
            git().tag().setObjectId(commit).setName(tagName).call();
            tagNames.forget();
        }
    }

    @Override
    public List<FileData> listFolders(String path) throws IOException {
        initializeGit(true);

        return iterate(path, new ListFoldersCommand());
    }

    @Override
    public FileData save(FileData folderData,
                         Iterable<FileItem> files,
                         ChangesetType changesetType) throws IOException {
        initializeGit(true);

        var writeLock = repositoryLock.writeLock();
        String commitId;
        log.debug("save(folderData, files, changesetType): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            commitId = saveMultipleFiles(folderData, files, changesetType);
        } catch (IOException e) {
            reset();
            throw e;
        } catch (Exception e) {
            reset();
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("save(folderData, files, changesetType): unlock");
        }

        monitor.fireOnChange();
        var saved = check(folderData.getName());
        // The root of the repository is no folder a check finds: the save tells it by the commit that holds the files.
        return saved == null && folderData.getName().isEmpty() ? rootOf(folderData, commitId) : saved;
    }

    /** The root of the repository at the commit that saved the files of several of its folders. */
    private FileData rootOf(FileData folderData, String commitId) {
        var root = new FileData();
        root.setName(folderData.getName());
        root.setBranch(branch);
        root.setAuthor(folderData.getAuthor());
        root.setComment(folderData.getComment());
        root.setVersion(commitId);
        return root;
    }

    void pull(UserInfo author) throws IOException {
        initializeGit(true);

        if (!remote) {
            return;
        }

        var writeLock = repositoryLock.writeLock();
        log.debug("pull(author): lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            checkoutForcedOrReset(branch);

            pull(null, author);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("pull(author): unlock");
        }

    }

    @Override
    public MergeOutcome merge(String branchFrom,
                              UserInfo author,
                              ConflictResolveData conflictResolveData) throws IOException {
        requireValidBranchName(branchFrom);
        initializeGit(true);

        var writeLock = repositoryLock.writeLock();
        log.debug("merge(): lock");
        lockForMerge(writeLock);
        String refToResetTo = null;
        MergeOutcome outcome;
        try {
            initLfsCredentials();

            checkoutForcedOrReset(branch);

            if (conflictResolveData == null) {
                pull(null, author);
            }
            var repository = git().getRepository();
            var before = repository.findRef(branch).getObjectId();
            refToResetTo = before.getName();

            var branchRef = repository.findRef(branchFrom);
            if (branchRef == null) {
                throw new IOException("Cannot find branch '%s'.".formatted(branchFrom));
            }
            var mergeResult = git().merge()
                    .include(branchRef)
                    .setCommit(false)
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF)
                    .call();

            validateNonConflictingMerge(mergeResult);

            List<MergedWorkbook> workbooks;
            if (conflictResolveData != null) {
                resolveConflict(mergeResult, conflictResolveData, author);
                workbooks = List.of();
            } else {
                workbooks = validateMergeConflict(mergeResult, true, branchFrom, author);
                applyMergeCommit(mergeResult, getMergeMessage(branchRef), author);
            }
            // The merge commit, not the tip after the pull below: the pull may bring in what others pushed meanwhile.
            var after = repository.findRef(branch).getObjectId();
            // Listed before the merge is published: a failure here undoes the merge, while one after the push would
            // report a published merge as failed.
            outcome = new MergeOutcome(before.getName(),
                    after.getName(),
                    changesBetween(repository, before, after, ""),
                    workbooks);

            pull(null, author);
            // The push publishes the merge, which finishes from here on: a push cut off half way may have published
            // it already. So nothing interrupts the merge any more, while a stop asked for before still undoes it,
            // as the merge is local up to here.
            MergePublishing.announce();
            stopIfInterrupted();
            push();
        } catch (IOException e) {
            resetToCommit(refToResetTo);
            throw e;
        } catch (Exception e) {
            resetToCommit(refToResetTo);
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("merge(): unlock");
        }

        monitor.fireOnChange();
        return outcome;
    }

    @Override
    public MergeScope getMergeScope(String from, String to) throws IOException {
        return readLocked("getMergeScope", () -> {
            var repository = git().getRepository();
            var source = resolveBranchTip(repository, from);
            var target = resolveBranchTip(repository, to);
            // The workbooks both branches changed are read, the ones kept in LFS with the credentials of the repository.
            initLfsCredentials();
            try {
                return scopeOf(repository, mergeBaseOf(repository, source, target), source, target,
                        trialMergeOf(repository));
            } finally {
                resetLfsCredentials();
            }
        });
    }

    @Override
    public UnmergedChanges getUnmergedChanges(String branch) throws IOException {
        return readLocked("getUnmergedChanges", () -> {
            var repository = git().getRepository();
            var tip = resolveBranchTip(repository, branch);
            var main = resolveBranchTip(repository, baseBranch);
            var files = new HashSet<String>();
            try (var treeWalk = new TreeWalk(repository)) {
                walkDiffering(treeWalk, repository, mergeBaseOf(repository, tip, main), tip, main);
                while (treeWalk.next()) {
                    if (!sameEntry(treeWalk, 1, 2)) {
                        files.add(treeWalk.getPathString());
                    }
                }
            }
            return new UnmergedChanges(tip.name(), files);
        });
    }

    @Override
    public RevisionChanges listChanges(String path, @Nullable String from, String to) throws IOException {
        return readLocked("listChanges", () -> {
            var repository = git().getRepository();
            try (var walk = new RevWalk(repository)) {
                var later = commitOf(walk, to);
                var earlier = from == null ? firstParentOf(walk, later) : commitOf(walk, from);
                return new RevisionChanges(earlier == null ? null : revisionOf(path, earlier),
                        revisionOf(path, later),
                        changesBetween(repository, earlier, later, path));
            }
        });
    }

    @Override
    public List<FileData> listNewRevisions(String path,
                                           Collection<String> known,
                                           String revision) throws IOException {
        return readLocked("listNewRevisions", () -> {
            try (var or = git().getRepository().newObjectReader();
                 var walk = headersWalk(or);
                 var history = headersWalk(or)) {
                history.markStart(commitOf(history, revision));
                for (var name : known) {
                    markKnown(history, name);
                }
                var tw = createTreeWalk(or, path, protectedFiles);
                var commits = new DescendantsFirstCommits(history.iterator());
                var revisions = new ListHistoryVisitor();
                while (commits.hasNext()) {
                    var commit = commits.next();
                    if (hasChangesInPath(tw, walk, commit)) {
                        // The walk leaves out the message and the author, which the revision tells
                        history.parseBody(commit);
                        revisions.visit(path, commit, commit.getName());
                    }
                }
                return revisions.getResult();
            }
        });
    }

    /** Leaves the history of the revision out of the walk. A revision the repository lost leaves out nothing. */
    private void markKnown(RevWalk history, String revision) throws IOException {
        try {
            history.markUninteresting(commitOf(history, revision));
        } catch (FileNotFoundException e) {
            log.debug("The known revision '{}' is not in the repository any more.", revision, e);
        }
    }

    @Override
    public @Nullable FileData findCommonRevision(String path, String first, String second) throws IOException {
        return readLocked("findCommonRevision", () -> {
            var repository = git().getRepository();
            try (var walk = new RevWalk(repository)) {
                var common = mergeBaseOf(repository, commitOf(walk, first), commitOf(walk, second));
                return common == null ? null : revisionOf(path, walk.parseCommit(common));
            }
        });
    }

    @Override
    public Set<String> findConflicts(String path, String first, String second) throws IOException {
        return readLocked("findConflicts", () -> {
            var repository = git().getRepository();
            try (var walk = new RevWalk(repository)) {
                var ours = commitOf(walk, first);
                var theirs = commitOf(walk, second);
                initLfsCredentials();
                try {
                    return trialMergeOf(repository).conflictsOf(mergeBaseOf(repository, ours, theirs), ours, theirs, path);
                } finally {
                    resetLfsCredentials();
                }
            }
        });
    }

    /** The estimate of the conflicts of a merge, reading a workbook kept in LFS as it is. */
    private TrialMerge trialMergeOf(Repository repository) {
        return new TrialMerge(repository, ignoredPaths, this::downloadLfs);
    }

    /** A commit of the folder as its history lists it, read when it is first asked about. */
    private FileData revisionOf(String path, RevCommit commit) {
        return new LazyFileData(branch, path, this, commit, null);
    }

    /**
     * The commit a revision names: a commit id, or a tag the history names a revision by.
     *
     * @throws FileNotFoundException when the revision names no commit of the repository: no object at all, one that
     *                               is not a commit, or a name no reference can carry
     */
    private RevCommit commitOf(RevWalk walk, String revision) throws IOException {
        if (namesRevision(revision)) {
            try {
                var commitId = getCommitByVersion(revision);
                if (commitId != null) {
                    return walk.parseCommit(commitId);
                }
            } catch (MissingObjectException | IncorrectObjectTypeException | AmbiguousObjectException
                     | RevisionSyntaxException e) {
                log.debug("Revision '{}' names no commit.", revision, e);
            }
        }
        throw new FileNotFoundException("Cannot find revision '%s'.".formatted(revision));
    }

    /**
     * The commit the given one was made on: for a merge, the branch the merge went into. A commit made on nothing has
     * none. It is parsed, so its author and message can be told when the walk keeps them.
     */
    private static @Nullable RevCommit firstParentOf(RevWalk walk, RevCommit commit) throws IOException {
        return commit.getParentCount() == 0 ? null : walk.parseCommit(commit.getParent(0));
    }

    /**
     * Compares the base, the source and the target tree in one walk: a file the source changed since the base and
     * the target does not hold as the source does yet is a change the merge brings in. A file both branches made
     * alike brings in nothing.
     *
     * <p>Of the files both branches changed, the estimate tells the ones that may conflict, in the same walk.
     *
     * @param base     the commit the branches parted at, or {@code null} when their histories have none in common
     * @param estimate tells whether a file both branches changed may conflict
     */
    private static MergeScope scopeOf(Repository repository,
                                      @Nullable ObjectId base,
                                      ObjectId source,
                                      ObjectId target,
                                      TrialMerge estimate) throws IOException {
        var changes = new ArrayList<FileChange>();
        var changedInBoth = new HashSet<String>();
        var conflicts = new HashSet<String>();
        try (var treeWalk = new TreeWalk(repository)) {
            walkDiffering(treeWalk, repository, base, source, target);
            while (treeWalk.next()) {
                if (!sameEntry(treeWalk, 1, 2)) {
                    changes.add(new FileChange(treeWalk.getPathString(), changeKindOf(treeWalk, 2, 1)));
                    if (!sameEntry(treeWalk, 0, 2)) {
                        changedInBoth.add(treeWalk.getPathString());
                        if (estimate.mayConflict(treeWalk.getPathString(), treeWalk)) {
                            conflicts.add(treeWalk.getPathString());
                        }
                    }
                }
            }
        }
        return new MergeScope(changes, changedInBoth, conflicts);
    }

    /**
     * Sets the walk to go through the files of the trees of the given commits where the first two differ. A missing
     * commit stands for an empty tree.
     */
    private static void walkDiffering(TreeWalk treeWalk,
                                      Repository repository,
                                      @Nullable ObjectId... commits) throws IOException {
        try (var walk = new RevWalk(repository)) {
            for (var commit : commits) {
                if (commit == null) {
                    treeWalk.addTree(new EmptyTreeIterator());
                } else {
                    treeWalk.addTree(walk.parseCommit(commit).getTree());
                }
            }
        }
        treeWalk.setRecursive(true);
        treeWalk.setFilter(FIRST_TWO_DIFFER);
    }

    /** Whether two trees of the walk hold the current path alike: both lack it, or both hold the same content. */
    static boolean sameEntry(TreeWalk treeWalk, int first, int second) {
        return treeWalk.getRawMode(first) == treeWalk.getRawMode(second) && treeWalk.idEqual(first, second);
    }

    private static ObjectId resolveBranchTip(Repository repository, String branch) throws IOException {
        var ref = findBranchRef(repository, branch);
        if (ref == null) {
            throw new IOException("Cannot find branch '%s'.".formatted(branch));
        }
        return ref.getObjectId();
    }

    /**
     * The commit the given commits parted at, or {@code null} when their histories have none in common. Of several
     * such commits, as a criss-cross history has, the first one is taken.
     */
    private static @Nullable RevCommit mergeBaseOf(Repository repository, AnyObjectId... commits) throws IOException {
        try (var walk = new RevWalk(repository)) {
            return mergeBaseOf(walk, commits);
        }
    }

    /**
     * The commit the given commits parted at, found with the given walk, or {@code null} when their histories have
     * none in common. Of several such commits, as a criss-cross history has, the first one is taken.
     *
     * <p>The walk is reset first, so it must serve no other walk at the time.
     */
    static @Nullable RevCommit mergeBaseOf(RevWalk walk, AnyObjectId... commits) throws IOException {
        walk.reset();
        walk.setRevFilter(RevFilter.MERGE_BASE);
        for (var commit : commits) {
            walk.markStart(walk.parseCommit(commit));
        }
        return walk.next();
    }

    /**
     * The files under a folder the second commit changes against the first one, compared tree against tree.
     *
     * @param from the first commit, or {@code null} for an empty tree
     * @param path the folder, or an empty path for the whole tree
     */
    private static List<FileChange> changesBetween(Repository repository,
                                                  @Nullable ObjectId from,
                                                  ObjectId to,
                                                  String path) throws IOException {
        try (var treeWalk = new TreeWalk(repository)) {
            walkDiffering(treeWalk, repository, from, to);
            if (!path.isEmpty()) {
                treeWalk.setFilter(AndTreeFilter.create(PathFilter.create(path), FIRST_TWO_DIFFER));
            }
            var changes = new ArrayList<FileChange>();
            while (treeWalk.next()) {
                changes.add(new FileChange(treeWalk.getPathString(), changeKindOf(treeWalk, 0, 1)));
            }
            return changes;
        }
    }

    /**
     * What becomes of the current path of the walk going from one of its trees to another.
     */
    private static FileChange.Kind changeKindOf(TreeWalk treeWalk, int from, int to) {
        if (treeWalk.getRawMode(from) == 0) {
            return FileChange.Kind.ADDED;
        }
        return treeWalk.getRawMode(to) == 0 ? FileChange.Kind.DELETED : FileChange.Kind.MODIFIED;
    }

    @Override
    public boolean isMergedInto(String from, String to) throws IOException {
        initializeGit(true);

        var readLock = repositoryLock.readLock();
        log.debug("isMergedInto(): lock");
        readLock.lock();
        try {
            initLfsCredentials();
            var repository = git().getRepository();
            return isMergedInto(repository.resolve(from), repository.resolve(to), true);
        } finally {
            resetLfsCredentials();
            readLock.unlock();
            log.debug("isMergedInto(): unlock");
        }
    }

    /**
     * Checks if commit with id {@code fromId} is merged to commit with id {@code toId}.
     *
     * @param fromId           origin
     * @param toId             destination
     * @param skipEmptyChanges If false, it works as in git: Determine if a commit is reachable from another commit. If
     *                         true, commits with empty changes will be skipped. In the latter case if there are no valuable changes
     *                         in other branch (for example only merge commits gotten from our branch), this method returns true. If
     *                         you are interested in all unmerged commits (including empty ones), use "false".
     * @return true if commit {@code fromId} is merged to commit with id {@code toId} and false otherwise.
     * @throws IOException if any error is occurred during this method
     */
    private boolean isMergedInto(ObjectId fromId, ObjectId toId, boolean skipEmptyChanges) throws IOException {
        var repository = git().getRepository();

        try (var revWalk = new RevWalk(repository)) {
            if (fromId == null || toId == null) {
                return false;
            }
            var fromCommit = revWalk.parseCommit(fromId);
            var toCommit = revWalk.parseCommit(toId);
            var merged = revWalk.isMergedInto(fromCommit, toCommit);
            if (!merged && skipEmptyChanges && fromCommit.getParentCount() == 2) {
                // fromCommit is a merge commit
                final var parent1 = fromCommit.getParent(0);
                final var parent2 = fromCommit.getParent(1);

                if (hasSameContent(parent1, fromCommit) || hasSameContent(parent2, fromCommit)) {
                    // Merge commit has same content as one of their parents
                    final var firstParentMerged = isMergedInto(parent1, toCommit, true);
                    final var secondParentMerged = isMergedInto(parent2, toCommit, true);
                    if (firstParentMerged && secondParentMerged) {
                        // If both parents are merged to our commit and one of the parents is same as child (merge
                        // commit), we can assume that the merge commit doesn't have any valuable updates.
                        // So we can assume that all valuable changes are merged.
                        return true;
                    }
                }
            }
            return merged;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private boolean hasSameContent(RevCommit commit1, RevCommit commit2) throws IOException {
        try (var diffFormatter = new DiffFormatter(NullOutputStream.INSTANCE)) {
            diffFormatter.setRepository(git().getRepository());
            List<DiffEntry> diffEntries = diffFormatter.scan(commit1, commit2);
            if (diffEntries.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Commits the files and publishes the commit.
     *
     * @return the commit that holds the files
     */
    private String saveMultipleFiles(FileData folderData,
                                     Iterable<FileItem> files,
                                     ChangesetType changesetType) throws IOException {

        String commitId = null;
        try {
            var checkoutOldVersion = checkoutBaseVersion(folderData);

            var commit = createCommit(folderData, files, changesetType);
            commitId = commit.getId().getName();

            resolveAndMerge(folderData, checkoutOldVersion, commit);
            addTagToCommit(commit, folderData.getAuthor());

            push();

            if (!remote) {
                collectGarbage();
            }
            return commitId;
        } catch (IOException e) {
            reset(commitId);
            throw e;
        } catch (Exception e) {
            reset(commitId);
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * Packs the local repository. A failure is only logged, because the saved changes are already committed.
     *
     * <p>Required in local mode only: in remote mode Git collects garbage on each fetch or merge, and that
     * automatic collection does not help a local repository.
     *
     * <p>The packs replaced by the new one are deleted at once. Git keeps them for an hour by default, so the
     * saves within an hour would keep a full copy of the repository each and fill the disk.
     */
    private void collectGarbage() {
        try {
            var gc = new GC((FileRepository) git().getRepository());
            gc.setPackExpire(Instant.now());
            gc.gc().join();
        } catch (Exception e) {
            log.warn(e.getMessage(), e);
        }
    }

    private RevCommit createCommit(FileData folderData,
                                   Iterable<FileItem> files,
                                   ChangesetType changesetType) throws IOException, GitAPIException {
        var relativeFolder = folderData.getName();

        var changedFiles = new ArrayList<String>();

        // Add new files and update existing ones. The index is written once for all of them, not once for each.
        var written = new ArrayList<String>();
        var savedFiles = new HashSet<File>();
        for (FileItem change : files) {
            var file = workTreeFile(change.getData().getName());
            savedFiles.add(file);
            if (writeInWorkspace(change, changedFiles)) {
                written.add(change.getData().getName());
            }
        }
        addToIndex(written);

        if (changesetType == ChangesetType.FULL) {
            // Remove absent files
            var basePath = getLocalGitRoot().getAbsolutePath();
            var folder = workTreeFile(relativeFolder);
            var absent = new ArrayList<String>();
            collectAbsentFiles(basePath, folder, savedFiles, absent);
            removeFromIndex(absent);
        }

        var commitCommand = git().commit()
                .setNoVerify(noVerify)
                .setMessage(getCommitMessage(folderData))
                .setCommitter(committerName(folderData.getAuthor()), committerEmail(folderData.getAuthor()));

        return commitChangedFiles(commitCommand);
    }

    private void applyChangeInWorkspace(FileItem change, Collection<String> changedFiles) throws IOException,
            GitAPIException {
        if (writeInWorkspace(change, changedFiles)) {
            addToIndex(List.of(change.getData().getName()));
        }
    }

    /**
     * Writes the file of the change to the work tree. A change without content removes the file from the work tree
     * and from the index. The path of a file written or removed is added to the changed files.
     *
     * @return whether the file is written, so it is yet to be added to the index
     */
    private boolean writeInWorkspace(FileItem change, Collection<String> changedFiles) throws IOException,
            GitAPIException {
        var path = change.getData().getName();
        var stream = change.getStream();
        var file = stream != null ? writableWorkTreeFile(path) : workTreeFile(path);
        createParent(file);

        if (stream != null) {
            try (var output = new FileOutputStream(file)) {
                stream.transferTo(output);
            }
            changedFiles.add(path);
            return true;
        }
        if (isInWorkTree(file)) {
            git().rm().addFilepattern(path).call();
            changedFiles.add(path);
        }
        return false;
    }

    /** Adds the files to the index in one go: each addition reads and writes the whole index. */
    private void addToIndex(Collection<String> paths) throws GitAPIException {
        if (!paths.isEmpty()) {
            var add = git().add();
            paths.forEach(add::addFilepattern);
            add.call();
        }
    }

    /** Removes the files from the work tree and from the index in one go. */
    private void removeFromIndex(Collection<String> paths) throws GitAPIException {
        if (!paths.isEmpty()) {
            var rm = git().rm();
            paths.forEach(rm::addFilepattern);
            rm.call();
        }
    }

    private RevCommit commitChangedFiles(CommitCommand commitCommand) throws GitAPIException {
        RevCommit commit;
        if (git().status().call().getUncommittedChanges().isEmpty()) {
            // For the cases:
            // 1) User modified a project, then manually reverted, then pressed save.
            // 2) Copy project that does not have rules.xml, check "Copy old revisions". The last one commit should
            // have changed rules.xml with changed project name but the project does not have rules.xml so there are
            // no changes
            // 3) Try to deploy several times same deploy configuration. For example if we need to trigger
            // webservices redeployment without actually changing projects.
            commit = commitCommand.setAllowEmpty(true).call();
        } else {
            commit = commitCommand.call();
        }
        return commit;
    }

    private void resolveAndMerge(FileData folderData,
                                 boolean checkoutOldVersion,
                                 RevCommit commit) throws GitAPIException, IOException {
        var conflictResolveData = folderData.getAdditionalData(ConflictResolveData.class);
        var lastCommit = commit;

        if (conflictResolveData != null) {
            lastCommit = resolveConflict(folderData.getAuthor(), conflictResolveData);
        }

        if (checkoutOldVersion || conflictResolveData != null) {
            // Merge detached commit to existing branch.
            checkoutForced(branch);
            var commitId = lastCommit.getId();
            var ref = new ObjectIdRef.Unpeeled(Ref.Storage.LOOSE, commitId.name(), commitId.copy());
            var mergeDetached = git().merge().include(commitId).setCommit(false).call();
            validateNonConflictingMerge(mergeDetached);
            validateMergeConflict(mergeDetached, false, folderData.getBranch(), folderData.getAuthor());
            applyMergeCommit(mergeDetached, getMergeMessage(ref), folderData.getAuthor());
        }
    }

    private RevCommit resolveConflict(UserInfo author, ConflictResolveData conflictResolveData) throws GitAPIException,
            IOException {
        // Merge with a commit we have a conflict.
        var mergeResult = git().merge()
                .include(getCommitByVersion(conflictResolveData.getCommitToMerge()))
                .call();

        return resolveConflict(mergeResult, conflictResolveData, author);
    }

    private RevCommit resolveConflict(MergeResult mergeResult,
                                      ConflictResolveData conflictResolveData,
                                      UserInfo author) throws IOException, GitAPIException {
        if (mergeResult.getMergeStatus() != MergeResult.MergeStatus.CONFLICTING) {
            log.debug("Merge status: {}", mergeResult.getMergeStatus());
            throw new IOException("There is no merge conflict, nothing to resolve.");
        }

        // Resolve merge conflict.
        var mergeMessage = conflictResolveData.getMergeMessage();
        if (mergeMessage == null) {
            mergeMessage = "Merge";
        }
        var conflictResolveCommit = git().commit()
                .setNoVerify(noVerify)
                .setMessage(mergeMessage)
                .setCommitter(committerName(author), committerEmail(author));

        var status = git().status().call();

        var changedFiles = new HashSet<String>();
        for (FileItem change : conflictResolveData.getResolvedFiles()) {
            // A resolution is no way to write an ignored file: it keeps the version of the branch merged into.
            if (!ignoredPaths.matches(change.getData().getName())) {
                applyChangeInWorkspace(change, changedFiles);
            }
        }
        keepTargetVersions(ignoredConflictsOf(mergeResult), changedFiles);

        for (String changed : status.getChanged()) {
            if (!changedFiles.contains(changed)) {
                git().add().addFilepattern(changed).call();
                changedFiles.add(changed);
            }
        }
        for (String added : status.getAdded()) {
            if (!changedFiles.contains(added)) {
                git().add().addFilepattern(added).call();
                changedFiles.add(added);
            }
        }
        for (String removed : status.getRemoved()) {
            if (!changedFiles.contains(removed)) {
                git().rm().addFilepattern(removed).call();
                changedFiles.add(removed);
            }
        }

        return commitChangedFiles(conflictResolveCommit);
    }

    /** The conflicted files of a merge that are ignored, in the order of their paths. */
    private Set<String> ignoredConflictsOf(MergeResult mergeResult) {
        return mergeResult.getConflicts()
                .keySet()
                .stream()
                .filter(ignoredPaths::matches)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Resolves the conflicts in the ignored files no resolution gave by the versions the branch a merge goes into
     * holds: a file the branch does not hold is deleted.
     */
    private void keepTargetVersions(Set<String> ignored,
                                    Set<String> changedFiles) throws IOException, GitAPIException {
        ignored.removeAll(changedFiles);
        if (ignored.isEmpty()) {
            return;
        }
        var target = resolveBranchId();
        if (target == null) {
            throw new IOException("Cannot find the branch '%s'".formatted(branch));
        }
        for (var path : ignored) {
            var file = parseHistory0(path, target, new ReadHistoryVisitor());
            try (var change = new FileItem(path, file == null ? null : file.getStream())) {
                applyChangeInWorkspace(change, changedFiles);
            }
        }
    }

    /**
     * The commit a version of a file names: a commit id, or the name of a tag. A version names the commit it was read
     * from, even when a tag has named the commit since; the name of a branch or another reference names none.
     */
    private @Nullable ObjectId commitOfVersion(String version) throws IOException {
        if (ObjectId.isId(version)) {
            return ObjectId.fromString(version);
        }
        if (!namesRevision(version)) {
            return null;
        }
        var repository = git().getRepository();
        var tag = repository.exactRef(Constants.R_TAGS + version);
        return tag == null ? null : TagNames.commitOf(repository.getRefDatabase(), tag);
    }

    // A revision is a commit id or passes isValidRefName, which rejects .. and absolute names; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private ObjectId getCommitByVersion(String version) throws IOException {
        if (ObjectId.isId(version)) {
            return ObjectId.fromString(version);
        }
        requireValidRefName(version);
        var ref = git().getRepository().findRef(version);
        if (ref == null) {
            // Version is a hash for commit
            return git().getRepository().resolve(version);
        }

        // Version is a tag.
        return TagNames.commitOf(git().getRepository().getRefDatabase(), ref);
    }

    @Override
    public Features supports() {
        return new FeaturesBuilder(this).setSupportsUniqueFileId(true).setSearchable(true).setFolders(true).build();
    }

    @Override
    public @Nullable String createRepositoryBranch(String newBranch, @Nullable String startPoint) throws IOException {
        requireValidBranchName(newBranch);
        initializeGit(true);

        var branchAbsentBefore = false;
        var writeLock = repositoryLock.writeLock();
        log.debug("createRepositoryBranch(): lock");
        writeLock.lock();
        try {
            initLfsCredentials();
            reset();

            branchAbsentBefore = !branchRefExists(git().getRepository(), newBranch);
            return branchAbsentBefore ? createGitBranch(newBranch, startPoint) : null;
        } catch (IOException e) {
            reset();
            rollbackBranchCreation(newBranch, branchAbsentBefore);
            throw e;
        } catch (Exception e) {
            reset();
            rollbackBranchCreation(newBranch, branchAbsentBefore);
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("createRepositoryBranch(): unlock");
        }
    }

    /** Returns the first commit of the branch, or {@code null} if the Git server has the same branch already. */
    private @Nullable String createGitBranch(String newBranch,
                                             @Nullable String startPoint) throws IOException, GitAPIException {
        if (isEmpty()) {
            throw new IOException("Cannot create a branch on the empty repository.");
        }
        var startCommit = startPoint == null ? null : resolveStartPoint(startPoint);

        checkoutForced(branch);
        var createBranchCommand = git().branchCreate().setName(newBranch);
        if (startCommit != null) {
            createBranchCommand.setStartPoint(startCommit);
        }
        var created = createBranchCommand.call();
        var remoteName = Constants.R_HEADS + newBranch;
        // The Git server may have a branch with this name already. The lease prevents a change of that branch.
        var createdOnServer = pushBranch(new RefSpec().setSource(newBranch).setDestination(remoteName),
                new RefLeaseSpec(remoteName, ObjectId.zeroId().name()));
        return createdOnServer ? created.getObjectId().name() : null;
    }

    private void rollbackBranchCreation(String branch, boolean branchAbsentBefore) {
        if (!branchAbsentBefore) {
            return;
        }
        try {
            git().branchDelete().setBranchNames(branch).call();
        } catch (Exception ignored) {
            // safe to ignore: rollback is best-effort and the original exception is rethrown
        }
    }

    @Override
    public void deleteRepositoryBranch(String branch) throws IOException {
        deleteBranch(branch, null);
    }

    @Override
    public void deleteRepositoryBranch(String branch, String tip) throws IOException {
        deleteBranch(branch, tip);
    }

    private void deleteBranch(String branch, @Nullable String expectedTip) throws IOException {
        requireValidBranchName(branch);
        initializeGit(true);

        var writeLock = repositoryLock.writeLock();
        log.debug("deleteRepositoryBranch(): lock");
        writeLock.lock();
        try {
            initLfsCredentials();
            reset();
            deleteGitBranch(branch, expectedTip);
        } catch (IOException e) {
            reset();
            throw e;
        } catch (Exception e) {
            reset();
            throw new IOException(e.getMessage(), e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("deleteRepositoryBranch(): unlock");
        }
    }

    private void deleteGitBranch(String branch, @Nullable String expectedTip) throws IOException, GitAPIException {
        if (baseBranch.equalsIgnoreCase(branch)) {
            throw new IOException("Cannot delete the base branch.");
        }
        if (expectedTip != null && !expectedTip.equals(resolveBranchTip(git().getRepository(), branch).name())) {
            throw new IOException("The branch '%s' is not deleted: it got new commits.".formatted(branch));
        }

        // Delete on the Git server first. If the server refuses, the local branch stays too.
        var remoteName = Constants.R_HEADS + branch;
        var deletion = new RefSpec().setSource(null).setDestination(remoteName);
        if (expectedTip == null) {
            pushBranch(deletion);
        } else {
            // The Git server may have newer commits than this repository, so the server checks the tip too.
            pushBranch(deletion, new RefLeaseSpec(remoteName, expectedTip));
        }

        // A checked out branch cannot be deleted, so switch the shared work tree to the base branch first.
        checkoutForced(baseBranch);
        if (git().getRepository().exactRef(remoteName) != null) {
            git().branchDelete().setBranchNames(branch).setForce(true).call();
        }
    }

    @Override
    public List<String> listBranches() throws IOException {
        initializeGit(true);

        var readLock = repositoryLock.readLock();
        readLock.lock();
        try {
            var branchNames = getAvailableBranches();
            var remotePrefix = Constants.R_REMOTES + Constants.DEFAULT_REMOTE_NAME + "/";
            var remoteBranches = git().branchList().setListMode(ListBranchCommand.ListMode.REMOTE).call();
            remoteBranches.stream()
                    .filter(ref -> !ref.isSymbolic())
                    .map(Ref::getName)
                    .filter(refName -> refName.startsWith(remotePrefix))
                    .map(refName -> refName.substring(remotePrefix.length()))
                    .forEach(branchNames::add);
            return new ArrayList<>(branchNames);
        } catch (GitAPIException e) {
            throw new IOException(e);
        } finally {
            readLock.unlock();
        }
    }

    @Override
    public Map<String, BranchStatus> getBranchStatuses(Collection<String> branchNames) throws IOException {
        return readBranches(branchNames, "status", (repository, walk, branchName) ->
                getBranchStatus(repository, walk, branchName, isBranchProtected(branchName)));
    }

    @Override
    public Map<String, BranchTreeRevision> getBranchTreeRevisions(Collection<String> branchNames,
                                                                  String path) throws IOException {
        if (branchNames.isEmpty()) {
            return Map.of();
        }
        var normalizedPath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return readBranches(branchNames, "tree revision", (repository, walk, branchName) ->
                getBranchTreeRevision(repository, walk, branchName, normalizedPath));
    }

    /**
     * Reads something of each of the branches. A branch that fails to be read is logged and left out.
     */
    private <T> Map<String, T> readBranches(Collection<String> branchNames,
                                            String what,
                                            BranchReader<T> reader) {
        if (branchNames.isEmpty()) {
            return Map.of();
        }
        initializeGit(true);

        var readLock = repositoryLock.readLock();
        readLock.lock();
        try {
            var repository = git().getRepository();
            var result = new HashMap<String, T>();
            try (var walk = new RevWalk(repository)) {
                for (String branchName : branchNames) {
                    try {
                        reader.read(repository, walk, branchName).ifPresent(value -> result.put(branchName, value));
                    } catch (IOException | RuntimeException e) {
                        log.warn("Failed to read {} for branch '{}'", what, branchName, e);
                    }
                }
            }
            return result;
        } finally {
            readLock.unlock();
        }
    }

    private interface BranchReader<T> {
        Optional<T> read(Repository repository, RevWalk walk, String branchName) throws IOException;
    }

    /**
     * Runs a reading of the repository under its read lock, after the repository is initialized.
     */
    private <T> T readLocked(String operation, IOCallable<T> reading) throws IOException {
        initializeGit(true);

        var readLock = repositoryLock.readLock();
        log.debug("{}(): lock", operation);
        readLock.lock();
        try {
            return reading.call();
        } finally {
            readLock.unlock();
            log.debug("{}(): unlock", operation);
        }
    }

    private interface IOCallable<T> {
        T call() throws IOException;
    }

    @Override
    public Map<String, Set<String>> getPresentPaths(Collection<String> commits,
                                                    Collection<String> paths) {
        if (commits.isEmpty()) {
            return Map.of();
        }
        initializeGit(true);

        var lookup = new PathLookup(paths);
        var readLock = repositoryLock.readLock();
        readLock.lock();
        try (var walk = new RevWalk(git().getRepository())) {
            // One reader serves every commit, so the trees the commits share are read once.
            var reader = walk.getObjectReader();
            var result = new HashMap<String, Set<String>>();
            for (String commitId : commits) {
                try {
                    var commit = findCommit(walk, commitId);
                    if (commit != null) {
                        result.put(commitId, lookup.presentIn(reader, commit));
                    }
                } catch (IOException | RuntimeException e) {
                    log.warn("Failed to read the paths of commit '{}'", commitId, e);
                }
            }
            return result;
        } finally {
            readLock.unlock();
        }
    }

    @Override
    public @NonNull Map<@NonNull String, @NonNull String> getForkPoints(@NonNull Collection<@NonNull String> commits,
                                                                        @NonNull String other) throws IOException {
        if (commits.isEmpty()) {
            return Map.of();
        }
        initializeGit(true);

        // The lock is held for the history of the other commit, then for one commit at a time, so a save never waits
        // for the whole batch.
        try (var walk = openWalk()) {
            var otherHistory = lockedHistory(walk, other);
            var result = new HashMap<String, String>();
            for (String commitId : commits) {
                // A batch of many commits gives up between them once its thread is interrupted, as at shutdown.
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException("Finding fork points was interrupted.");
                }
                try {
                    var forkPoint = lockedForkPoint(walk, commitId, otherHistory);
                    if (forkPoint != null) {
                        result.put(commitId, forkPoint.name());
                    }
                } catch (IOException | RuntimeException e) {
                    log.warn("Failed to find where the branch of commit '{}' parted from commit '{}'",
                            commitId,
                            other,
                            e);
                }
            }
            return result;
        }
    }

    /**
     * A walk over the repository, which a write may replace while it is not locked. It keeps no commit message: a
     * fork point needs the parents of a commit only.
     */
    @Locked.Read("repositoryLock")
    private RevWalk openWalk() {
        return headersWalk(git().getRepository());
    }

    /**
     * The commit a commit id names with all its ancestors, read under the read lock.
     *
     * <p>A walk that stops where two histories meet finds that place by the commit times, so it misses shared commits
     * when the times go back.
     *
     * @param walk a walk that is not started yet
     * @throws IOException if the commit is not found or its history cannot be read
     */
    @Locked.Read("repositoryLock")
    private Set<RevCommit> lockedHistory(RevWalk walk, String commitId) throws IOException {
        var commit = findCommit(walk, commitId);
        if (commit == null) {
            throw new IOException("Commit '%s' to compare with is not found.".formatted(commitId));
        }
        walk.markStart(commit);
        var history = new HashSet<RevCommit>();
        for (var next = walk.next(); next != null; next = walk.next()) {
            history.add(next);
        }
        return history;
    }

    /**
     * The first commit of the first-parent history of a commit that the history of another commit holds, read under
     * the read lock. The branch of the commit was created from the other one there, or last merged into it. Merging
     * the other one into the branch does not move it, as the first parent of such a merge is the branch's own commit.
     *
     * @return {@code null} when the commit is not found or its first-parent history never reaches the other one's
     */
    @Locked.Read("repositoryLock")
    private @Nullable RevCommit lockedForkPoint(RevWalk walk,
                                                String commitId,
                                                Set<RevCommit> otherHistory) throws IOException {
        var point = findCommit(walk, commitId);
        while (point != null && !otherHistory.contains(point)) {
            point = firstParentOf(walk, point);
        }
        return point;
    }

    /**
     * The commit a commit id names.
     *
     * @return the commit, or {@code null} when the value is not a commit id or names no commit
     */
    private static @Nullable RevCommit findCommit(RevWalk walk, String commitId) throws IOException {
        if (!ObjectId.isId(commitId)) {
            return null;
        }
        try {
            return walk.parseCommit(ObjectId.fromString(commitId));
        } catch (MissingObjectException | IncorrectObjectTypeException e) {
            log.debug("Commit '{}' is not found.", commitId, e);
            return null;
        }
    }

    /** Adds every folder that leads to the path, from the root down, without the path itself. */
    private static void addAncestors(String path, Set<String> ancestors) {
        for (var slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            ancestors.add(path.substring(0, slash));
        }
    }

    /**
     * The paths one {@link #getPresentPaths} call looks for, prepared once and checked against each commit with one
     * walk of its tree. The walk enters only the folders that lead to a path looked for.
     */
    private static final class PathLookup {
        private final Map<String, List<String>> givenByPath = new HashMap<>();
        private final Set<String> ancestors = new HashSet<>();
        private final List<String> rootPaths = new ArrayList<>();
        private final @Nullable TreeFilter filter;

        PathLookup(Collection<String> paths) {
            for (var given : paths) {
                var path = given.endsWith("/") ? given.substring(0, given.length() - 1) : given;
                if (path.isEmpty()) {
                    rootPaths.add(given);
                } else {
                    givenByPath.computeIfAbsent(path, ignored -> new ArrayList<>()).add(given);
                    addAncestors(path, ancestors);
                }
            }
            filter = givenByPath.isEmpty() ? null : PathFilterGroup.createFromStrings(givenByPath.keySet());
        }

        Set<String> presentIn(ObjectReader reader, RevCommit commit) throws IOException {
            var present = new HashSet<>(rootPaths);
            if (filter == null) {
                return present;
            }
            try (var treeWalk = new TreeWalk(reader)) {
                treeWalk.addTree(commit.getTree());
                treeWalk.setFilter(filter);
                while (treeWalk.next()) {
                    var path = treeWalk.getPathString();
                    var given = givenByPath.get(path);
                    if (given != null) {
                        present.addAll(given);
                    }
                    if (treeWalk.isSubtree() && ancestors.contains(path)) {
                        treeWalk.enterSubtree();
                    }
                }
            }
            return present;
        }
    }

    private static Optional<BranchTreeRevision> getBranchTreeRevision(Repository repository,
                                                                      RevWalk walk,
                                                                      String branchName,
                                                                      String path) throws IOException {
        var branchRef = findBranchRef(repository, branchName);
        if (branchRef == null) {
            return Optional.empty();
        }

        walk.reset();
        var tip = walk.parseCommit(branchRef.getObjectId());
        var treeRevision = getTreeRevision(repository, tip, path);
        var tipAffectsPath = tip.getParentCount() == 0;
        for (var parent : tip.getParents()) {
            var parentRevision = getTreeRevision(repository, walk.parseCommit(parent), path);
            if (!Objects.equals(treeRevision, parentRevision)) {
                tipAffectsPath = true;
                break;
            }
        }
        return Optional.of(new BranchTreeRevision(tip.getName(), treeRevision, tipAffectsPath));
    }

    private static @Nullable String getTreeRevision(Repository repository,
                                                    RevCommit commit,
                                                    String path) throws IOException {
        if (path.isEmpty()) {
            return commit.getTree().getName();
        }
        try (var treeWalk = TreeWalk.forPath(repository, path, commit.getTree())) {
            return treeWalk == null ? null : treeWalk.getObjectId(0).getName();
        }
    }

    private static Optional<BranchStatus> getBranchStatus(Repository repository,
                                                          RevWalk walk,
                                                          String branchName,
                                                          boolean protectedBranch) throws IOException {
        var branchRef = findBranchRef(repository, branchName);
        if (branchRef == null) {
            return Optional.empty();
        }
        walk.reset();
        walk.setRevFilter(RevFilter.ALL);
        var tip = walk.parseCommit(branchRef.getObjectId());
        walk.parseBody(tip);
        var ident = tip.getAuthorIdent();
        var author = new UserInfo(ident.getName(), ident.getEmailAddress(), ident.getName());
        var lastAt = ident.getWhenAsInstant();
        var message = tip.getShortMessage();
        var revision = tip.getName();
        return Optional.of(new BranchStatus(author, lastAt, message, revision, protectedBranch));
    }

    @Override
    public GitRepository forBranch(String branch) throws IOException {
        requireValidBranchName(branch);
        initializeGit(true);

        var readLock = repositoryLock.readLock();
        readLock.lock();
        try {
            log.debug("forBranch(): read: lock");
            initLfsCredentials();

            var empty = isEmpty();
            if (!branchRefExists(git().getRepository(), branch) && !empty) {
                throw new IOException("Cannot find branch '%s'".formatted(branch));
            }
            if (localBranchExists(branch) || empty) {
                // Nothing to create, so building the view writes nothing. Doing it under the shared read lock keeps
                // a repository-wide branch scan from blocking concurrent readers on the write lock.
                return createRepository(branch);
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            readLock.unlock();
            log.debug("forBranch(): read: unlock");
        }
        // A local tracking branch must be created for the requested branch, which is a write.
        var writeLock = repositoryLock.writeLock();
        log.debug("forBranch(): write: lock");
        writeLock.lock();
        try {
            initLfsCredentials();

            return createRepository(branch);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            resetLfsCredentials();
            writeLock.unlock();
            log.debug("forBranch(): write: unlock");
        }
    }

    private static boolean branchRefExists(Repository repository, String branch) throws IOException {
        return findBranchRef(repository, branch) != null;
    }

    /**
     * Whether the branch is checked out locally. A branch known only as a remote ref is not.
     */
    private boolean localBranchExists(String branch) throws IOException {
        return git().getRepository().exactRef(Constants.R_HEADS + branch) != null;
    }

    /**
     * Finds the local branch, or the remote one when the branch is not checked out locally.
     *
     * <p>A name that is not a valid branch name, such as a path leading outside the references, finds nothing.
     */
    private static @Nullable Ref findBranchRef(Repository repository, String branch) throws IOException {
        var localName = Constants.R_HEADS + branch;
        if (!Repository.isValidRefName(localName)) {
            return null;
        }
        var local = repository.exactRef(localName);
        return local != null
                ? local
                : repository.exactRef(Constants.R_REMOTES + Constants.DEFAULT_REMOTE_NAME + "/" + branch);
    }

    private GitRepository createRepository(String branch) throws IOException, GitAPIException {
        if (!localBranchExists(branch) && !isEmpty()) {
            createRemoteTrackingBranch(git(), branch);
        }

        var repo = new GitRepository();

        repo.setId(id);
        repo.setName(name);
        repo.setUri(uri);
        repo.setLogin(login);
        repo.setPassword(password);
        repo.credentialsProvider = credentialsProvider;
        repo.setLocalRepositoriesFolder(localRepositoriesFolder);
        repo.gitRootFactory = gitRootFactory;
        repo.localGitRoot = localGitRoot;
        repo.remote = remote;
        repo.setBranch(branch);
        repo.protectedBranchFilter = protectedBranchFilter;
        repo.baseBranch = baseBranch; // Base branch is only one
        repo.setTagPrefix(tagPrefix);
        repo.ignoredPaths = ignoredPaths;
        repo.protectedFiles = protectedFiles;
        repo.setListenerTimerPeriod(listenerTimerPeriod);
        repo.setConnectionTimeout(connectionTimeout);
        repo.git.set(git());
        repo.repositoryLock = repositoryLock; // must be common for all instances because git
        // repository is same
        repo.lfsDownloadLocks = lfsDownloadLocks; // must be common for all instances because LFS files are same
        repo.remoteRepoLock = remoteRepoLock; // must be common for all instances because git
        // repository is same
        repo.monitor = monitor;
        repo.mergeBases = mergeBases;
        repo.tagNames = tagNames;
        repo.useLFS = useLFS;
        repo.branchView = true;
        return repo;
    }

    private void createRemoteTrackingBranch(Git git, String branch) throws GitAPIException {
        git.branchCreate()
                .setName(branch)
                .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.TRACK)
                .setStartPoint(Constants.DEFAULT_REMOTE_NAME + "/" + branch)
                .call();
    }

    TreeSet<String> getAvailableBranches() throws GitAPIException {
        return getAvailableBranches(git());
    }

    private TreeSet<String> getAvailableBranches(Git git) throws GitAPIException {
        var branchNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

        List<Ref> refs = git.branchList().call();
        for (Ref ref : refs) {
            var branchName = ref.getName();
            if (branchName.startsWith(Constants.R_HEADS)) {
                branchName = branchName.substring(Constants.R_HEADS.length());
                branchNames.add(branchName);
            }
        }
        return branchNames;
    }

    /**
     * Sends a branch to the Git server, or deletes it there.
     *
     * @return {@code false} if the Git server had the branch at the same commit already
     */
    private boolean pushBranch(RefSpec refSpec, RefLeaseSpec... leases) throws GitAPIException, IOException {
        if (!remote) {
            return true;
        }

        var push = git().push()
                .setRefSpecs(refSpec)
                .setRefLeaseSpecs(leases)
                .setTimeout(connectionTimeout);

        var credentials = getCredentialsProvider(GitActionType.PUSH_BRANCH);
        if (credentials != null) {
            push.setCredentialsProvider(credentials);
        }

        Iterable<PushResult> results = push.call();
        successAuthentication(GitActionType.PUSH_BRANCH);
        validatePushResults(results);
        return StreamSupport.stream(results.spliterator(), false)
                .flatMap(result -> result.getRemoteUpdates().stream())
                .noneMatch(update -> update.getStatus() == RemoteRefUpdate.Status.UP_TO_DATE);
    }

    /** Collects the paths of the files in the folder that are not saved, but the ignored ones. */
    private void collectAbsentFiles(String baseAbsolutePath,
                                    File directory,
                                    Collection<File> toSave,
                                    Collection<String> absent) {
        var found = directory.listFiles();

        if (found != null) {
            for (File file : found) {
                var relativePath = file.getAbsolutePath()
                        .substring(baseAbsolutePath.length())
                        .replace('\\', '/');
                if (relativePath.startsWith("/")) {
                    relativePath = relativePath.substring(1);
                }
                // A full save keeps the ignored files: no one in OpenL Studio sees them to save them.
                if (!ignoredPaths.matches(relativePath)) {
                    collectAbsentFile(baseAbsolutePath, file, relativePath, toSave, absent);
                }
            }
        }
    }

    private void collectAbsentFile(String baseAbsolutePath,
                                   File file,
                                   String relativePath,
                                   Collection<File> toSave,
                                   Collection<String> absent) {
        // A link to a folder is a file of the repository: it is removed, not walked into.
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
            collectAbsentFiles(baseAbsolutePath, file, toSave, absent);
        } else if (!toSave.contains(file)) {
            absent.add(relativePath);
        }
    }

    /**
     * Replaces the quoted path that follows the marker in the header of a diff with the given path.
     *
     * <p>Only the header, which ends before the first hunk, is changed. A diff without hunks is returned as is.
     */
    private static String replaceQuotedPath(String diff, String marker, String path) {
        var hunk = diff.indexOf("\n@@");
        var start = diff.indexOf(marker);
        if (hunk < 0 || start < 0 || start > hunk) {
            return diff;
        }
        var from = start + marker.length();
        var to = diff.indexOf('"', from);
        if (to < 0 || to > hunk) {
            return diff;
        }
        return diff.substring(0, from) + path + diff.substring(to);
    }

    /** Whether the working tree holds the file: a symbolic link counts, even one that leads to nothing. */
    private static boolean isInWorkTree(File file) {
        return Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    private void createParent(File file) throws FileNotFoundException {
        var parentFile = file.getParentFile();
        if (parentFile != null && !parentFile.mkdirs() && !parentFile.exists()) {
            throw new FileNotFoundException("Cannot create the folder " + parentFile.getAbsolutePath());
        }
    }

    private static String getCommitMessage(FileData data) {
        return StringUtils.trimToEmpty(data.getComment());
    }

    private String getMergeMessage(Ref r) throws IOException {
        return new MergeMessageFormatter().format(List.of(r), git().getRepository().exactRef(Constants.HEAD));
    }

    /**
     * Checks out the version the saved changes are based on.
     *
     * <p>It is the head of the branch, unless the changes are based on an older version of the saved path.
     *
     * @return whether an older version is checked out, so the new commit must be merged into the branch
     * @throws IOException if the older version is not a valid reference name, such as a path leading outside the
     *                     references
     */
    private boolean checkoutBaseVersion(FileData data) throws GitAPIException, IOException {
        var baseVersion = data.getVersion();
        var checkoutOldVersion = isCheckoutOldVersion(data.getName(), baseVersion);
        if (checkoutOldVersion) {
            requireValidRefName(baseVersion);
        }
        checkoutForcedOrReset(checkoutOldVersion ? baseVersion : branch);
        return checkoutOldVersion;
    }

    /**
     * Tells whether the data is saved over a version that lacks the latest change of the path, which the save must then
     * be merged with.
     *
     * <p>A project stands on the head of the branch, so a save based on an older head that holds the latest change of
     * the project, as when only other projects changed since, is not taken for a save of an old version. A branch
     * without a commit, as in a repository just created, has no version to be older than.
     */
    boolean isCheckoutOldVersion(String path, String baseVersion) throws IOException {
        var branchId = baseVersion == null ? null : resolveBranchId();
        if (branchId == null) {
            return false;
        }
        var commit = findLatestChange(git(), branchId, path);
        var base = namesRevision(baseVersion) ? getCommitByVersion(baseVersion) : null;
        return commit != null && !isMergedInto(commit, base, false);
    }

    private void requireValidBranchName(String branch) throws IOException {
        if (!isValidBranchName(branch)) {
            throw new IOException("Invalid branch name '%s'".formatted(branch));
        }
    }

    /**
     * Resolves the commit a new branch starts from: a commit id, or a branch or tag name.
     *
     * @throws IOException if the start point is not a valid reference name or names no commit
     */
    // A revision is a commit id or passes isValidRefName, which rejects .. and absolute names; taint analysis misses it.
    @SuppressWarnings({"javasecurity:S2083", "javasecurity:S6549"})
    private RevCommit resolveStartPoint(String startPoint) throws IOException {
        ObjectId commitId;
        if (ObjectId.isId(startPoint)) {
            commitId = ObjectId.fromString(startPoint);
        } else {
            requireValidRefName(startPoint);
            commitId = git().getRepository().resolve(startPoint);
        }
        if (commitId == null) {
            throw new IOException("Cannot resolve " + startPoint);
        }
        try (var walk = new RevWalk(git().getRepository())) {
            return walk.parseCommit(commitId);
        }
    }

    /**
     * Whether the value can name a revision: a commit id, or a name a reference can carry. A path leading outside the
     * references names none.
     */
    private static boolean namesRevision(String revision) {
        return ObjectId.isId(revision) || Repository.isValidRefName(Constants.R_REFS + revision);
    }

    /**
     * Rejects a revision that is not a valid reference name, such as a path leading outside the references.
     */
    private static void requireValidRefName(String revision) throws IOException {
        if (!Repository.isValidRefName(Constants.R_REFS + revision)) {
            throw new IOException("Invalid revision '%s'".formatted(revision));
        }
    }

    @Override
    public boolean isValidBranchName(String s) {
        return s != null && Repository.isValidRefName(Constants.R_HEADS + s);
    }

    @Override
    public boolean branchExists(String branch) throws IOException {
        for (String existedBranch : listBranches()) {
            if (existedBranch.equalsIgnoreCase(branch)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns Git repository that can safely be closed.<br/>
     * If our instance of GitRepository is not closed, returns Git object that reuses existing Repository instance. In
     * this case close() method does nothing: Repository object is managed by GitRepository.<br/>
     * If our instance of GitRepository is closed, returns Git object with a new Repository instance so the caller must
     * close it.<br/>
     * So we have a general rule: when you use getClosableGit(), you must always close returned object.
     */
    Git getClosableGit() throws IOException {
        if (closed) {
            return Git.open(getLocalGitRoot());
        }
        return new Git(git().getRepository());
    }

    /**
     * Resolves a repository-relative path to a file in the local working tree.
     *
     * <p>A folder of the path that is a symbolic link is refused, as a link committed to the repository may lead
     * outside the working tree.
     *
     * @throws java.nio.file.InvalidPathException if the path is absolute or not normalized, so it could point
     *                                            outside the working tree
     * @throws IOException                        if a folder of the path is a symbolic link
     */
    private File workTreeFile(String path) throws IOException {
        validatePath(path);
        var root = getLocalGitRoot().toPath();
        var file = resolveInside(root, path);
        for (var folder = file.getParent(); folder != null && !folder.equals(root); folder = folder.getParent()) {
            refuseLink(path, folder);
        }
        return file.toFile();
    }

    /**
     * Resolves a path against the working tree and refuses one that leaves it.
     *
     * <p>The check of the path itself knows no Windows drive: {@code C:/x} passes it and resolves to another place
     * on Windows.
     *
     * @throws InvalidPathException if the resolved path is outside the working tree
     */
    static Path resolveInside(Path root, String path) {
        var file = root.resolve(path);
        if (!file.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize())) {
            throw new InvalidPathException(path, "Path is outside the working tree");
        }
        return file;
    }

    /**
     * Resolves a repository-relative path to a file in the local working tree that is written. Neither the file nor
     * a folder of its path may be a symbolic link, which writing would follow.
     *
     * @throws IOException if the file or a folder of its path is a symbolic link
     */
    private File writableWorkTreeFile(String path) throws IOException {
        var file = workTreeFile(path);
        refuseLink(path, file.toPath());
        return file;
    }

    private static void refuseLink(String path, Path file) throws IOException {
        if (Files.isSymbolicLink(file)) {
            throw new IOException("The path '%s' goes through the symbolic link '%s'.".formatted(path,
                    file.getFileName()));
        }
    }

    private File getLocalGitRoot() throws IOException {
        if (localGitRoot != null) {
            return localGitRoot;
        }
        throw new IOException("Git repository is not initialized");
    }

    private CredentialsProvider getCredentialsProvider(GitActionType actionType) {
        if (credentialsProvider != null) {
            credentialsProvider.validateAuthorizationState(actionType);
        }
        return credentialsProvider;
    }

    private void successAuthentication(GitActionType actionType) {
        if (credentialsProvider != null) {
            credentialsProvider.successAuthentication(actionType);
        }
    }

    private void initLfsCredentials() {
        if (credentialsProvider != null && useLFS) {
            LfsFactory.setCredentialsProvider(credentialsProvider);
        }
    }

    private void resetLfsCredentials() {
        if (credentialsProvider != null && useLFS) {
            LfsFactory.removeCredentialsProvider();
        }
    }

    /**
     * The content of a file kept in LFS in place of its pointer, or the file itself when it is no pointer.
     *
     * <p>The first read of the content downloads it. The other reads of the same content wait, as they would find a
     * part of it otherwise.
     */
    private ObjectLoader downloadLfs(ObjectLoader loader) throws IOException {
        var pointer = useLFS ? lfsPointerOf(loader) : null;
        if (pointer == null) {
            return loader;
        }
        var lock = lfsDownloadLocks.computeIfAbsent(pointer.getOid().name(), id -> new ReentrantLock());
        lock.lock();
        try {
            return LfsBlobFilter.smudgeLfsBlob(git().getRepository(), loader);
        } finally {
            lock.unlock();
        }
    }

    private static @Nullable LfsPointer lfsPointerOf(ObjectLoader loader) throws IOException {
        try (var stream = loader.openStream()) {
            return LfsPointer.parseLfsPointer(stream);
        }
    }

    private void configureBuiltInLFS(Repository repository) throws IOException {
        useLFS = isLfsApplied(repository);

        if (useLFS) {
            log.info("LFS is enabled for repository '{}'.", name);
            installBuiltInLfs(repository);
            renameLfsPrePushHook(repository);
        }
    }

    /**
     * @return true if the .gitattributes file of the branch applies the LFS filter
     */
    private boolean isLfsApplied(Repository repository) throws IOException {
        try (var walk = new RevWalk(repository)) {
            var branchId = resolveBranchId(repository);
            if (branchId != null) {
                var commit = walk.parseCommit(branchId);

                try (TreeWalk rootWalk = buildTreeWalk(repository, Constants.DOT_GIT_ATTRIBUTES, commit.getTree())) {
                    var loader = repository.open(rootWalk.getObjectId(0));
                    return new String(loader.getBytes(), StandardCharsets.UTF_8).contains("filter=lfs");
                } catch (FileNotFoundException ignored) {
                    // .gitattributes does not exist; LFS is not configured
                }
            }
        }
        return false;
    }

    private static void installBuiltInLfs(Repository repository) throws IOException {
        try {
            var installed = repository.getConfig()
                    .getBoolean(ConfigConstants.CONFIG_FILTER_SECTION,
                            ConfigConstants.CONFIG_SECTION_LFS,
                            ConfigConstants.CONFIG_KEY_USEJGITBUILTIN,
                            false);
            if (!installed) {
                LfsFactory.getInstance().getInstallCommand().setRepository(repository).call();
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static void renameLfsPrePushHook(Repository repository) throws IOException {
        var hookFile = repository.getFS().findHook(repository, PrePushHook.NAME);
        if (hookFile != null) {
            try (var input = new FileInputStream(hookFile)) {
                var content = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                if (content.contains("git lfs")) {
                    // Rename pre-push hook otherwise we will be spammed with warning message (if native git with
                    // LFS is found)
                    log.info(
                            "Rename pre-push hook to avoid conflict between LFS built-in hook and existing pre-push hook. Repo: {}",
                            repository);
                    var from = hookFile.getPath();
                    var to = from + ".renamed";
                    var renamed = hookFile.renameTo(new File(to));
                    if (!renamed) {
                        log.warn("Cannot rename '{}' to '{}'", from, to);
                    }
                }
            }
        }
    }

    private final class GitRevisionGetter implements RevisionGetter {

        private final AtomicReference<@Nullable ObjectId> seen = new AtomicReference<>();

        /**
         * The head of the branch. A head that has moved forgets the versions read from the tags: a change made outside
         * OpenL Studio may have tagged a commit too.
         */
        @Override
        public @Nullable Object getRevision() {
            try {
                initializeGit(true);

                var revision = getLastRevision();
                if (revision != null && !revision.equals(seen.getAndSet(revision))) {
                    tagNames.forget();
                }
                return revision;
            } catch (Exception e) {
                log.warn(e.getMessage(), e);
                return null;
            }
        }
    }

    private interface WalkCommand<T> {
        T apply(Repository repository, TreeWalk rootWalk, String baseFolder) throws IOException,
                GitAPIException;
    }

    private interface HistoryVisitor<T> {
        /**
         * Visit commit for a file with a path {@code fullPath}
         *
         * @param fullPath      full path to the file
         * @param commit        visiting commit
         * @param commitVersion commit version. Either tag name or commit hash.
         * @return true if we should stop iterating history (we found needed information) and false if not found or
         * should iterate all commits
         */
        boolean visit(String fullPath, RevCommit commit, String commitVersion) throws IOException, GitAPIException;

        /**
         * Get accumulated result
         */
        T getResult();

        default FileData getLastVisited() {
            throw new IllegalStateException("Is not implemented!");
        }
    }

    private final class ListCommand implements WalkCommand<List<FileData>> {

        private final ObjectId start;
        private final RevCommit revCommit;

        private ListCommand(ObjectId start) {
            this.start = start;
            this.revCommit = null;
        }

        private ListCommand(RevCommit revCommit) {
            this.start = revCommit.getId();
            this.revCommit = revCommit;
        }

        @Override
        public List<FileData> apply(Repository repository,
                                    TreeWalk rootWalk,
                                    String baseFolder) throws IOException {
            if (rootWalk == null) {
                return List.of();
            }
            // Iterate files in folder
            var files = new ArrayList<FileData>();
            if (rootWalk.getFilter() == TreeFilter.ALL) {
                while (rootWalk.next()) {
                    files.add(createFileData(rootWalk, baseFolder, start));
                }
            } else if (rootWalk.getTreeCount() > 0 && FileMode.TREE.equals(rootWalk.getFileMode(0))) {
                // Only a folder holds files. A path that names one file is walked as a tree otherwise, and
                // Git answers that the blob is not a tree.
                try (var dirWalk = new TreeWalk(repository)) {
                    dirWalk.addTree(rootWalk.getObjectId(0));
                    dirWalk.setRecursive(true);
                    while (dirWalk.next()) {
                        if (revCommit != null) {
                            files.add(new LazyFileData(branch,
                                    baseFolder + dirWalk.getPathString(),
                                    GitRepository.this,
                                    revCommit,
                                    getFileId(dirWalk)));
                        } else {
                            files.add(createFileData(dirWalk, baseFolder, start));
                        }
                    }
                }
            }

            return files;
        }
    }

    private final class ListFoldersCommand implements WalkCommand<List<FileData>> {
        @Override
        public List<FileData> apply(Repository repository,
                                    TreeWalk rootWalk,
                                    String baseFolder) throws IOException {
            if (rootWalk != null) {
                if (rootWalk.getFilter() == TreeFilter.ALL) {
                    return collectFolderData(rootWalk, baseFolder);
                }
                // Only a folder holds folders, and a path naming one file is walked as a tree otherwise.
                if (rootWalk.getTreeCount() > 0 && FileMode.TREE.equals(rootWalk.getFileMode(0))) {
                    try (var dirWalk = new TreeWalk(repository)) {
                        dirWalk.addTree(rootWalk.getObjectId(0));
                        return collectFolderData(dirWalk, baseFolder);
                    }
                }
            }

            return List.of();
        }

        private List<FileData> collectFolderData(TreeWalk rootWalk, String baseFolder) throws IOException {
            var files = new ArrayList<FileData>();
            rootWalk.setRecursive(false);
            var start = resolveBranchId();
            while (rootWalk.next()) {
                if (FileMode.TREE.equals(rootWalk.getFileMode())) {
                    files.add(createFileData(rootWalk, baseFolder, start));
                }
            }

            return files;
        }
    }

    private final class CheckCommand implements WalkCommand<FileData> {
        @Override
        public @Nullable FileData apply(Repository repository,
                                        TreeWalk rootWalk,
                                        String baseFolder) throws IOException {
            if (rootWalk != null && StringUtils.isNotEmpty(baseFolder)) {
                return createFileData(rootWalk, "", resolveBranchId());
            }
            return null;
        }
    }

    private final class ReadCommand implements WalkCommand<FileItem> {
        @Override
        public @Nullable FileItem apply(Repository repository,
                                        TreeWalk rootWalk,
                                        String baseFolder) throws IOException {
            if (rootWalk != null && StringUtils.isNotEmpty(baseFolder)) {
                var fileData = createFileData(rootWalk, "", resolveBranchId());
                var loader = downloadLfs(repository.open(rootWalk.getObjectId(0)));
                return new FileItem(fileData, loader.openStream());
            }
            return null;
        }
    }

    private final class ListHistoryVisitor implements HistoryVisitor<List<FileData>> {
        private final Repository repository;
        private final List<FileData> history = new ArrayList<>();
        private FileData last;

        private ListHistoryVisitor() {
            repository = git().getRepository();
        }

        @Override
        public boolean visit(String fullPath, RevCommit commit, String commitVersion) throws IOException {
            var tree = commit.getTree();

            FileData data;
            try (TreeWalk rootWalk = buildTreeWalk(repository, fullPath, tree)) {
                data = createFileData(rootWalk, commit);
            } catch (FileNotFoundException e) {
                log.debug("File '{}' is absent in the commit {}", fullPath, commitVersion, e);
                data = new LazyFileData(branch,
                        fullPath,
                        GitRepository.this,
                        commit,
                        null);
                // Must mark it as deleted explicitly because the file can be erased outside OpenL Studio.
                data.setDeleted(true);
            }

            last = data;
            history.add(data);
            return false;
        }

        @Override
        public List<FileData> getResult() {
            Collections.reverse(history);
            return history;
        }

        @Override
        public FileData getLastVisited() {
            return last;
        }
    }

    private final class ListFilesHistoryVisitor implements HistoryVisitor<List<FileData>> {
        private final Repository repository;
        private final List<FileData> history = new ArrayList<>();

        private ListFilesHistoryVisitor() {
            repository = git().getRepository();
        }

        @Override
        public boolean visit(String fullPath, RevCommit commit, String commitVersion) throws IOException {
            var tree = commit.getTree();

            try (TreeWalk rootWalk = buildTreeWalk(repository, fullPath, tree)) {
                history.addAll(new ListCommand(commit).apply(repository, rootWalk, fullPath));
            } catch (FileNotFoundException ignored) {
                // path does not exist in this commit tree; history remains empty
            }

            return true;
        }

        @Override
        public List<FileData> getResult() {
            Collections.reverse(history);
            return history;
        }
    }

    private final class CheckHistoryVisitor implements HistoryVisitor<FileData> {
        private final Repository repository;
        @Getter
        private FileData result;

        private CheckHistoryVisitor() {
            repository = git().getRepository();
        }

        @Override
        public boolean visit(String fullPath, RevCommit commit, String commitVersion) throws IOException {
            var tree = commit.getTree();

            try (TreeWalk rootWalk = buildTreeWalk(repository, fullPath, tree)) {
                result = FileMode.TREE.equals(rootWalk.getFileMode()) && StringUtils.isNotEmpty(fullPath)
                        ? createFolderData(rootWalk, commit)
                        : createFileData(rootWalk, commit);
            } catch (FileNotFoundException e) {
                result = null;
            }

            return true;
        }

        /**
         * The folder at the commit. The commit is its version. The folder tells who changed it last, as the commit may
         * be one of another project. It finds that alone, so the folders of the head keep the walk they share.
         */
        private FileData createFolderData(TreeWalk dirWalk, RevCommit commit) {
            var fullPath = dirWalk.getPathString();
            var commits = new FirstCommits(GitRepository.this, commit, fullPath);
            return withFolderId(new LazyFileData(branch, fullPath, GitRepository.this, commits, commit, null), dirWalk);
        }
    }

    private final class ReadHistoryVisitor implements HistoryVisitor<FileItem> {
        private final Repository repository;
        @Getter
        private FileItem result;

        private ReadHistoryVisitor() {
            repository = git().getRepository();
        }

        @Override
        public boolean visit(String fullPath, RevCommit commit, String commitVersion) throws IOException {
            var tree = commit.getTree();

            try (TreeWalk rootWalk = buildTreeWalk(repository, fullPath, tree)) {
                var fileData = createFileData(rootWalk, commit);
                var loader = downloadLfs(repository.open(rootWalk.getObjectId(0)));
                result = new FileItem(fileData, loader.openStream());
            } catch (FileNotFoundException e) {
                result = null;
            }

            return true;
        }
    }

    private static final class PatternIdRevFilter extends PatternMatchRevFilter {
        private PatternIdRevFilter(String pattern) {
            super(pattern, true, true, Pattern.CASE_INSENSITIVE);
        }

        @Override
        protected CharSequence text(RevCommit cmit) {
            return cmit.getId().getName();
        }

        // JGit declares RevFilter.clone() abstract and copies filters through it.
        // A filter is immutable, so a new instance with the same pattern is the copy.
        @SuppressWarnings({"java:S2975", "java:S1182"})
        @Override
        public RevFilter clone() {
            return new PatternIdRevFilter(pattern());
        }
    }

    private static final class SubStringIdRevFilter extends SubStringRevFilter {
        private SubStringIdRevFilter(String patternText) {
            super(patternText);
        }

        @Override
        protected RawCharSequence text(RevCommit cmit) {
            var id = cmit.getId().getName();
            return new RawCharSequence(id.getBytes(StandardCharsets.UTF_8), 0, id.length());
        }
    }

}
