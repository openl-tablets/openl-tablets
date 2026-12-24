package org.openl.studio.projects.service.history;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.stereotype.Service;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.instantiation.ReloadType;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.project.resolving.ProjectResolvingException;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.admin.AdministrationSettings;
import org.openl.rules.workspace.lw.impl.FolderHelper;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.LockedException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.model.history.ProjectHistoryItem;
import org.openl.util.FileReplacement;
import org.openl.util.FileUtils;

@Service
@Slf4j
@RequiredArgsConstructor
public class ProjectHistoryService {

    private static final String CURRENT_VERSION = "_current";
    private static final String REVISION_VERSION = "Revision Version";

    @Qualifier("designRepositoryAclService")
    private final RepositoryAclService designRepositoryAclService;

    public List<ProjectHistoryItem> getLocalHistory(RulesProject project, @Nullable String moduleName) {
        return readHistory(resolveHistoryLocation(project, moduleName).historyFolder());
    }

    private List<ProjectHistoryItem> readHistory(Path projectHistoryPath) {
        var dir = projectHistoryPath.toFile();
        var historyListFiles = dir.list();
        if (historyListFiles == null || historyListFiles.length <= 1) {
            return List.of();
        }
        Arrays.sort(historyListFiles, Comparator.reverseOrder());
        var collect = Arrays.stream(historyListFiles)
                .map(this::createItem)
                .collect(Collectors.toList());
        var revisionVersion = collect.removeFirst();
        collect.add(revisionVersion);
        return collect;
    }

    /** A module of the project, the first one when no name is given. A workbook the repository ignores is none. */
    private static Module resolveModule(RulesProject project, @Nullable String moduleName) {
        try {
            var descriptor = ProjectResolver.getInstance()
                    .resolve(projectFolderOf(project), project.getLocalRepository()::ignores);
            if (descriptor == null) {
                throw new NotFoundException("project.identifier.message");
            }
            return descriptor.getModules()
                    .stream()
                    .filter(module -> moduleName == null || moduleName.equals(module.getName()))
                    .findFirst()
                    .orElseThrow(() -> new NotFoundException("project.module.identifier.message"));
        } catch (ProjectResolvingException e) {
            throw new NotFoundException("project.identifier.message");
        }
    }

    public List<File> getHistoryVersions(RulesProject project,
                                         @Nullable String moduleName,
                                         List<String> versions) {
        var historyFolder = resolveHistoryLocation(project, moduleName).historyFolder();
        return versions.stream().map(version -> getHistoryVersion(historyFolder, version)).toList();
    }

    /**
     * Restores a version of a workbook from the local history.
     *
     * <p>A caller who may not write the workbook is refused at once. The files change only in the turn of the project,
     * so a request refused while it waits changes nothing.
     */
    public void restore(RulesProject asRequested,
                        @Nullable String moduleName,
                        String versionToRestore,
                        WebStudio webStudio) throws IOException, ProjectException, ProjectResolvingException {
        resolveWritable(asRequested, moduleName);
        // Another request may open another project meanwhile, and the model would then compile that one again.
        var project = webStudio.takeTurn(asRequested);
        var location = resolveWritable(project, moduleName);
        var requested = getHistoryVersion(location.historyFolder(), versionToRestore);
        var currentSourceFile = location.module().getRulesPath().toFile();
        // Another program may have written the file since the last save: the history keeps that version too, so
        // that the restore can be undone, and the version saved last is restored over it. Keeping it takes the
        // current mark off the version saved last.
        save(location.historyFolder().toString(), currentSourceFile);
        var fileToRestore = requested.isFile() ? requested : unmarked(requested);
        var currentVersion = getCurrentVersion(location.historyFolder().toString());
        if (fileToRestore.equals(currentVersion)) {
            return;
        }

        try {
            // Written whole, as a save writes it: Excel or an IDE reading the file never meets it half written.
            FileReplacement.replace(currentSourceFile.toPath(), out -> Files.copy(fileToRestore.toPath(), out));
        } catch (FileSystemException e) {
            throw new LockedException(
                    currentSourceFile.getName().contains(".xls") ? "restore.xls-file.message" : "restore.file.message");
        }
        reloadOpenedModule(webStudio, currentSourceFile);
        markAsCurrent(fileToRestore);
        removeCurrentVersion(currentVersion);
        settleLocalChanges(project);
    }

    /** Where the history of the module is, once the caller may write the module. */
    private HistoryLocation resolveWritable(RulesProject project, @Nullable String moduleName) throws ProjectException {
        var location = resolveHistoryLocation(project, moduleName);
        requireWriteAccess(project.getArtefact(location.module().getRulesRootPath()));
        return location;
    }

    /**
     * Tells the project modified by what its files hold now: the workbook is written past the workspace, and one
     * restored as it was saved leaves no change to save.
     *
     * <p>The restore is done already, so a failure to tell does not fail it: the project is then taken as modified.
     */
    private static void settleLocalChanges(RulesProject project) {
        try {
            project.settleLocalChanges();
        } catch (ProjectException | IllegalStateException e) {
            log.warn("Cannot tell whether the '{}' project is modified after a restore. It is taken as modified.",
                    project.getBusinessName(),
                    e);
            project.setModified();
        }
    }

    /**
     * Has the session compile the project open again when it was compiled from the restored workbook, so that it
     * reads what the workbook holds now and does not take the restore for a change made by another program.
     *
     * <p>The module open is compiled again by itself; any other module compiled with it drops all that was compiled.
     * A session that compiled nothing from the workbook keeps what it compiled.
     */
    private static void reloadOpenedModule(WebStudio webStudio, File restoredSource)
            throws IOException, ProjectResolvingException {
        var currentModule = webStudio.getCurrentModule();
        var model = webStudio.getModel();
        if (currentModule == null || model == null) {
            return;
        }
        if (Files.isSameFile(currentModule.getRulesPath(), restoredSource.toPath())) {
            model.reset(ReloadType.SINGLE);
        } else if (model.isCompiledFrom(restoredSource.toPath())) {
            model.reset(ReloadType.RELOAD);
        }
    }

    /**
     * Keeps what the workbook at the given path holds now, before a write replaces it.
     *
     * <p>A workbook the editor saves keeps its own history: the editor writes through the workbook itself,
     * and a listener on it records every save. A workbook written any other way — generated from a
     * specification, restored, copied in — is written straight into the workspace, where that listener never
     * hears of it. Such a caller keeps the version it is about to replace by asking here, before it writes,
     * and records what it wrote by asking again afterwards.
     *
     * <p>A path holding no file yet is nothing to keep, and is ignored.
     *
     * @param project      project the workbook belongs to
     * @param workbookPath the workbook, relative to the project
     */
    public void keepBeforeWrite(RulesProject project, String workbookPath) {
        var workbook = workbookOf(project, workbookPath);
        if (workbook != null) {
            init(historyFolderOf(project, workbookPath), workbook);
        }
    }

    /**
     * Records the workbook at the given path as the version the project now reads.
     *
     * <p>Answered by the copy kept before the write: a version equal to the one already recorded is not
     * recorded twice.
     *
     * @param project      project the workbook belongs to
     * @param workbookPath the workbook, relative to the project
     */
    public void recordWritten(RulesProject project, String workbookPath) {
        var workbook = workbookOf(project, workbookPath);
        if (workbook != null) {
            save(historyFolderOf(project, workbookPath), workbook);
        }
    }

    private static String historyFolderOf(RulesProject project, String workbookPath) {
        return historyOf(project).resolve(workbookPath).toString();
    }

    /**
     * The folder of the edit history of the project in the workspace of the user.
     *
     * <p>A project edited in place keeps its history in the workspace too, never in the folder of the design
     * repository.
     *
     * @see FolderHelper#resolveHistoryFolder(RulesProject)
     */
    private static Path historyOf(RulesProject project) {
        return project.getLocalRepository()
                .getWorkspaceFolder()
                .resolve(FolderHelper.resolveHistoryFolder(project));
    }

    private static @Nullable File workbookOf(RulesProject project, String workbookPath) {
        var workbook = projectFolderOf(project).resolve(workbookPath).toFile();
        return workbook.isFile() ? workbook : null;
    }

    private static Path projectFolderOf(RulesProject project) {
        return project.getLocalRepository().getRoot().resolve(project.getFolderPath());
    }

    private static HistoryLocation resolveHistoryLocation(RulesProject project, @Nullable String moduleName) {
        if (!project.isOpened()) {
            throw new ConflictException("project.not.opened.message");
        }
        var module = resolveModule(project, moduleName);
        return new HistoryLocation(module, historyOf(project).resolve(module.getRulesRootPath()));
    }

    private static File getHistoryVersion(Path historyFolder, String version) {
        try {
            var normalizedHistoryFolder = historyFolder.toAbsolutePath().normalize();
            var versionPath = normalizedHistoryFolder.resolve(version).normalize();
            var fileName = versionPath.getFileName();
            if (fileName == null
                    || !version.equals(fileName.toString())
                    || !normalizedHistoryFolder.equals(versionPath.getParent())
                    || !Files.isRegularFile(versionPath, LinkOption.NOFOLLOW_LINKS)) {
                throw new NotFoundException("file.version.not.found.message");
            }
            return versionPath.toFile();
        } catch (InvalidPathException e) {
            throw new NotFoundException("file.version.not.found.message");
        }
    }

    private record HistoryLocation(Module module, Path historyFolder) {
    }

    public void deleteProjectHistory(RulesProject project) throws IOException {
        requireWriteAccess(project);
        if (!project.isOpened()) {
            throw new ConflictException("project.not.opened.message");
        }
        var historyFolder = historyOf(project);
        if (Files.exists(historyFolder)) {
            FileUtils.delete(historyFolder);
        }
    }

    private void requireWriteAccess(AProjectArtefact artefact) {
        if (!designRepositoryAclService.isGranted(artefact, List.of(BasePermission.WRITE))) {
            throw new ForbiddenException("default.message");
        }
    }

    public void deleteAllHistory() throws IOException {
        String projectHistoryHome = Props.text(AdministrationSettings.USER_WORKSPACE_HOME);
        var userWorkspace = new File(projectHistoryHome);
        if (userWorkspace.exists() && userWorkspace.isDirectory()) {
            // The history of every project lives in the .history folder of each user workspace directory.
            Files.walkFileTree(userWorkspace.toPath(), new HashSet<>(), 2, new DeleteHistoryVisitor());
        }
    }

    public static void init(String storagePath, File source) {
        var destFile = new File(storagePath);
        if (destFile.exists() && destFile.listFiles().length > 0) {
            return;
        }
        try {
            FileUtils.copy(source, new File(storagePath, REVISION_VERSION + CURRENT_VERSION));
        } catch (Exception e) {
            log.error("Cannot add file", e);
        }
    }

    /**
     * Deletes the edit history the given workspace keeps for a project.
     *
     * <p>A project with no history is left as it is.
     *
     * @param workspace   workspace of the user the history belongs to
     * @param projectName project whose history is deleted
     */
    public static void deleteHistory(UserWorkspace workspace, String projectName) throws IOException {
        var history = workspace.getLocalWorkspace().getLocation().toPath()
                .resolve(FolderHelper.HISTORY_FOLDER)
                .resolve(projectName);
        if (Files.exists(history)) {
            FileUtils.delete(history);
        }
    }

    /**
     * Deletes the edit history the given workspace keeps for a project, where the project writes it.
     *
     * <p>A project edited in place keeps its history apart from the copies in the workspace. The history of a copy
     * that has the name of such a project is left as it is.
     *
     * @param workspace workspace of the user the history belongs to
     * @param project   project whose history is deleted
     */
    public static void deleteHistory(UserWorkspace workspace, RulesProject project) throws IOException {
        if (!project.isInPlace()) {
            deleteHistory(workspace, project.getBusinessName());
            return;
        }
        var history = historyOf(project);
        if (Files.exists(history)) {
            FileUtils.delete(history);
        }
    }

    public static void save(String storagePath, File source) {
        Objects.requireNonNull(source);
        File currentVersion = getCurrentVersion(storagePath);
        if (currentVersion != null) {
            try {
                // Compared as they are read: a workbook of hundreds of megabytes is never held in memory.
                if (Files.mismatch(currentVersion.toPath(), source.toPath()) != -1) {
                    FileUtils.copy(source, newVersion(storagePath));
                    removeCurrentVersion(currentVersion);
                    deleteHistoryOverLimit(storagePath);
                }
            } catch (IOException e) {
                log.error("Cannot add file", e);
            }
        }
    }

    private static final class DeleteHistoryVisitor extends SimpleFileVisitor<Path> {
        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
            if (isHistoryFolder(dir)) {
                FileUtils.delete(dir);
                return FileVisitResult.SKIP_SUBTREE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            if (attrs.isDirectory() && isHistoryFolder(file)) {
                FileUtils.delete(file);
            }
            return FileVisitResult.CONTINUE;
        }

        private static boolean isHistoryFolder(Path path) {
            var name = path.getFileName();
            return name != null && FolderHelper.HISTORY_FOLDER.equals(name.toString());
        }
    }

    private static void deleteHistoryOverLimit(String storagePath) {
        Integer count = Props.integer("project.history.count");
        if (count == null) {
            // Infinity history
            return;
        }
        var dir = new File(storagePath);
        var files = dir.listFiles();
        if (files == null) {
            return;
        }
        try {
            Arrays.sort(files);
            for (var i = 0; i < files.length - count - 1; i++) {
                var file = files[i];
                FileUtils.delete(file.toPath());
            }
            if (count == 0) {
                var revisionVersion = new File(storagePath, REVISION_VERSION);
                if (revisionVersion.exists()) {
                    markAsCurrent(revisionVersion);
                }
            }
        } catch (Exception e) {
            log.error("Cannot delete history", e);
        }
    }

    private static File getCurrentVersion(String storagePath) {
        var dir = new File(storagePath);
        var historyListFiles = dir.list();
        if (historyListFiles == null) {
            return null;
        }
        Arrays.sort(historyListFiles, Comparator.reverseOrder());
        for (String file : historyListFiles) {
            if (file.endsWith(CURRENT_VERSION)) {
                return new File(storagePath, file);
            }
        }
        return null;
    }

    /** Marks the file as the version the module is currently at. */
    private static void markAsCurrent(File version) throws IOException {
        Files.move(version.toPath(),
                Path.of(version.getPath() + CURRENT_VERSION),
                StandardCopyOption.REPLACE_EXISTING);
    }

    /** Takes the current version mark off the file, leaving it an ordinary history entry. */
    private static void removeCurrentVersion(@Nullable File currentVersion) throws IOException {
        if (currentVersion != null) {
            Files.move(currentVersion.toPath(), unmarked(currentVersion).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * A new current version, named by the time it is kept at.
     *
     * <p>Two versions kept within the same millisecond, such as the one another program wrote and the write that
     * follows it, are named apart.
     */
    private static File newVersion(String storagePath) {
        var time = System.currentTimeMillis();
        while (new File(storagePath, Long.toString(time)).exists()
                || new File(storagePath, time + CURRENT_VERSION).exists()) {
            time++;
        }
        return new File(storagePath, time + CURRENT_VERSION);
    }

    /** The history entry a version is once the current version mark is taken off it. */
    private static File unmarked(File version) {
        return new File(version.getPath().replaceAll(CURRENT_VERSION + "$", ""));
    }

    /**
     * The history entry of a stored version, with the moment the version was kept at.
     *
     * <p>A version named by no time, such as the revision a module was opened at, has no moment.
     */
    private ProjectHistoryItem createItem(String name) {
        var version = name.split("_")[0];
        Instant modifiedOn;
        try {
            modifiedOn = Instant.ofEpochMilli(Long.parseLong(version));
        } catch (NumberFormatException e) {
            modifiedOn = null;
        }
        return new ProjectHistoryItem(name, modifiedOn, name.endsWith(CURRENT_VERSION));
    }
}
