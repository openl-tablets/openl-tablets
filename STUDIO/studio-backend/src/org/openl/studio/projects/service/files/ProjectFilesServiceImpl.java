package org.openl.studio.projects.service.files;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.google.common.util.concurrent.Striped;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.acls.model.Permission;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectFolder;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.webstudio.util.NameChecker;
import org.openl.rules.webstudio.web.admin.AdministrationSettings;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.LockedException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.exception.PreconditionFailedException;
import org.openl.studio.common.exception.RestRuntimeException;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.common.validation.FileIntegrityValidator;
import org.openl.studio.projects.model.files.FolderNode;
import org.openl.studio.projects.model.files.FsNode;
import org.openl.studio.projects.service.ProjectDiscovery;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.projects.validator.file.ProjectDescriptorValidator;
import org.openl.util.FileLockedException;
import org.openl.util.FileUtils;
import org.openl.util.StringUtils;
import org.openl.util.formatters.FileNameFormatter;

/**
 * Implementation of {@link ProjectFilesService}.
 *
 * <p>Listing and search walk the artefact tree iteratively, so a deeply nested mount does not exhaust
 * the stack. Copy and ZIP streaming recurse, bounded by the depth of the copied or zipped subtree.
 */
@Slf4j
@RequiredArgsConstructor
@Service
@Validated
public class ProjectFilesServiceImpl implements ProjectFilesService {

    /**
     * The size above which content is refused as a project descriptor. A {@code rules.xml} is a few
     * kilobytes; the cap keeps an oversized upload from being read into memory to be validated, and
     * from being written to the project unchecked.
     *
     * <p>The cap stays close to the size a descriptor really has, so that the memory a single write
     * can claim stays small however many writes arrive at once.
     */
    private static final int MAX_DESCRIPTOR_SIZE = 1024 * 1024;
    private static final String FILE_READ_FAILED = "file.read.failed.message";
    /** A file stands where the path names a folder. */
    private static final String PATH_NOT_FOLDER = "file.path.not.folder.message";

    private final AclProjectsHelper aclProjectsHelper;
    private final FileNodeMapper resourceMapper;
    private final FileSearchSupport searchSupport;
    private final FileArchiveSupport archiveSupport;
    private final ProjectDescriptorCleaner descriptorCleaner;
    private final BeanValidationProvider validationProvider;
    private final UploadFormatting uploadFormatting;
    private final IgnoredPaths ignoredPaths;
    private final ProjectFiles projectFiles;
    /**
     * Whether a folder without {@code rules.xml} is found as a project by its Excel files. Without it, a folder of a
     * repository with folders is a project only by its {@code rules.xml}.
     */
    @Value("${" + AdministrationSettings.PROJECT_DETECT_BY_EXCEL_FILES + ":false}")
    private final boolean detectProjectsByExcelFiles;

    /**
     * Held by a write based on a version from the comparison to the end of the write, so that two writes based on the
     * same version never both pass: the second one is compared with what the first one left.
     */
    private final ReentrantLock versionedWrites = new ReentrantLock();
    /**
     * The lock of a project a deletion written straight to its design repository holds from the read of the files to
     * the end of the deletion, so that two deletions never both pass the check that the project keeps the files making
     * it a project: the second one reads what the first one left. Deletions of other projects do not wait for it.
     */
    private final Striped<Lock> writtenThroughDeletes = Striped.lock(64);

    @Override
    public List<FsNode> getResources(@NotNull FileRoot root,
                                       @NotNull FileCriteriaQuery query,
                                       boolean recursive,
                                       @NotNull FileViewMode viewMode,
                                       String version) {
        root.requireReadable();
        var projectFolder = root.readFolder(version);
        var baseFolder = resolveBaseFolder(projectFolder, query);

        var filter = buildFilterCriteria(query);

        if (viewMode == FileViewMode.NESTED && recursive) {
            return buildNested(root, baseFolder, filter);
        }
        return buildFlatList(root, baseFolder, filter, recursive);
    }

    @Override
    public AProjectResource getResource(@NotNull FileRoot root, @NotBlank String path, String version) {
        root.requireReadable();
        var resource = findFileArtefact(root.readFolder(version), path);
        requirePermission(resource, BasePermission.READ);
        return resource;
    }

    @Override
    public FsNode getNode(@NotNull FileRoot root, @NotBlank String path, String version) {
        return resourceMapper.map(getResource(root, path, version), root);
    }

    @Override
    public FileWriteOutcome updateResource(@NotNull FileRoot root,
                                           @NotBlank String path,
                                           @NotNull InputStream content,
                                           @Nullable String expectedVersion) {
        root.requireModifiable();
        lockIfClosed(root);
        lockIfVersioned(expectedVersion);
        try {
            var resource = findFileArtefact(root.readFolder(null), path);
            refuseOutdated(resource, path, expectedVersion);
            return replaceFile(root, resource, path, content);
        } finally {
            unlockIfVersioned(expectedVersion);
            unlockIfClosed(root);
        }
    }

    /**
     * Replaces the content of a file. The caller has checked the mount and reserved a closed project.
     */
    private FileWriteOutcome replaceFile(FileRoot root, AProjectResource resource, String path, InputStream content) {
        requirePermission(resource, BasePermission.WRITE);
        try {
            // Formatting can change a workbook even when its uploaded bytes match the working copy.
            if (root instanceof ProjectFileRoot projectRoot && !projectRoot.writesThrough()
                    && !uploadFormatting.formats(List.of(path))) {
                return replaceWorkingCopy(projectRoot, resource, path, content);
            }
            // Validated before the project is reserved, so a rejected write leaves no lock behind. The
            // validated content is closed here as well, so a write that never happens leaves nothing behind.
            try (var validatedContent = validateContent(root, path, content)) {
                lockForEditing(root, path);
                resource.setContent(formatted(root, path, validatedContent));
            }
            root.awaitIndex();
            return FileWriteOutcome.REPLACED;
        } catch (ProjectException | IOException e) {
            throw failed(e, "file.update.failed.message");
        }
    }

    /** Compare the upload with the working copy before you lock the project. Include unsaved edits. */
    private FileWriteOutcome replaceWorkingCopy(ProjectFileRoot root, AProjectResource resource,
                                                String path, InputStream content) throws IOException, ProjectException {
        try (var upload = verifiedUpload(root, path, content);
             var input = Channels.newInputStream(upload)) {
            if (hasSameContent(resource, input)) {
                return FileWriteOutcome.KEPT;
            }
            upload.position(0);
            root.lockForEditing();
            resource.setContent(input);
            return FileWriteOutcome.REPLACED;
        }
    }

    /** The file list can still contain a file that another program deleted. */
    private static boolean hasSameContent(AProjectResource file, InputStream input)
            throws IOException, ProjectException {
        try (var current = file.getContent()) {
            return IOUtils.contentEquals(current, input);
        } catch (ProjectException e) {
            if (e.getCause() instanceof FileNotFoundException) {
                return false;
            }
            throw e;
        }
    }

    private SeekableByteChannel verifiedUpload(ProjectFileRoot root, String path, InputStream content)
            throws IOException {
        var name = fileName(path);
        var upload = descriptorOwner(root, path) == null ? content : validateDescriptor(root, content);
        try {
            return FileIntegrityValidator.verifiedCopy(name, upload);
        } catch (FileIntegrityValidator.InvalidContentException e) {
            throw FileIntegrityValidator.damagedContent(name, e);
        }
    }

    @Override
    public void deleteResource(@NotNull FileRoot root, @NotBlank String path, @Nullable String expectedVersion) {
        root.requireModifiable();
        validateExistingPath(path);
        // Found before any lock is taken, so a failure to find it leaves none held.
        var writtenThrough = writtenThrough(root);
        var deletes = writtenThrough == null
                ? null
                : writtenThroughDeletes.get(deletesKey(writtenThrough.getProject()));
        lockIfClosed(root);
        lockIfVersioned(expectedVersion);
        if (deletes != null) {
            deletes.lock();
        }
        try {
            var current = root.readFolder(null);
            var found = findArtefactByPath(current, path);
            if (found == null) {
                throw new NotFoundException("file.not.found.message");
            }
            if (found instanceof AProjectResource resource) {
                refuseOutdated(resource, path, expectedVersion);
            }
            requirePermission(found, BasePermission.DELETE);
            keepDescriptor(root, path);
            keepProject(writtenThrough, current, found);
            lockForEditing(root, path);
            if (root instanceof ProjectFileRoot) {
                descriptorCleaner.unregisterModules(root, found);
            }
            found.delete();
            root.forgetFiles();
            root.awaitIndex();
        } catch (ProjectException | IOException e) {
            throw failed(e, "file.delete.failed.message");
        } finally {
            if (deletes != null) {
                deletes.unlock();
            }
            unlockIfVersioned(expectedVersion);
            unlockIfClosed(root);
        }
    }

    @Override
    public void copyResource(@NotNull FileRoot root,
                             @NotBlank String sourcePath,
                             @NotBlank String destinationPath) {
        root.requireModifiable();
        validateWritePath(root, destinationPath);
        lockIfClosed(root);
        try {
            var current = root.readFolder(null);
            var source = findExistingArtefact(current, sourcePath);
            requirePermission(source, BasePermission.READ);
            requireNotPlacedIntoItself(source, sourcePath, destinationPath, "file.copy.into.itself.message");
            requireFree(current, destinationPath, "file.copy.failed.message");
            lockForEditing(root, destinationPath);
            var targetFolder = resolveOrCreateFolders(root, current, destinationPath,
                    true, "file.copy.path.conflict.message");
            copyArtefact(source, targetFolder, FilePaths.name(destinationPath));
            root.awaitIndex();
        } catch (ProjectException | IOException e) {
            throw failed(e, "file.copy.failed.message");
        } finally {
            unlockIfClosed(root);
        }
    }

    @Override
    public void moveResource(@NotNull FileRoot root,
                             @NotBlank String sourcePath,
                             @NotBlank String destinationPath) {
        root.requireModifiable();
        validateWritePath(root, destinationPath);
        lockIfClosed(root);
        try {
            var current = root.readFolder(null);
            var source = findExistingArtefact(current, sourcePath);
            requirePermission(source, BasePermission.READ);
            requirePermission(source, BasePermission.DELETE);
            requireNotPlacedIntoItself(source, sourcePath, destinationPath, "file.move.into.itself.message");
            requireFree(current, destinationPath, "file.move.failed.message");
            keepDescriptor(root, sourcePath);
            lockForEditing(root, sourcePath, destinationPath);
            var targetFolder = resolveOrCreateFolders(root, current, destinationPath,
                    true, "file.move.path.conflict.message");
            String fileName = FilePaths.name(destinationPath);
            copyArtefact(source, targetFolder, fileName);
            deleteSourceOrRollback(source, targetFolder, fileName, destinationPath);
            root.forgetFiles();
            root.awaitIndex();
        } catch (ProjectException | IOException e) {
            throw failed(e, "file.move.failed.message");
        } finally {
            unlockIfClosed(root);
        }
    }

    @Override
    public void createResource(@NotNull FileRoot root,
                               @NotBlank String path,
                               @NotNull InputStream content,
                               boolean createFolders) {
        root.requireModifiable();
        validateWritePath(root, path);
        lockIfClosed(root);
        try {
            addFile(root, root.readFolder(null), path, content, createFolders);
        } finally {
            unlockIfClosed(root);
        }
    }

    /**
     * Adds a new file. The caller has checked the mount and the path and reserved a closed project.
     *
     * @param current the mount as it is read now
     */
    private void addFile(FileRoot root, AProjectFolder current, String path, InputStream content,
                         boolean createFolders) {
        try {
            // An opened project is reserved only once the content is known to be writable, so a rejected
            // write leaves no lock behind. A closed project is reserved beforehand, as it is for the other
            // modifications, so the content is not validated against a state another user is changing.
            try (var validatedContent = validateContent(root, path, content)) {
                lockForEditing(root, path);
                var targetFolder = resolveOrCreateFolders(root, current, path,
                        createFolders, PATH_NOT_FOLDER);
                targetFolder.addResource(FilePaths.name(path), formatted(root, path, validatedContent));
            }
            root.awaitIndex();
        } catch (ProjectException | IOException e) {
            throw failed(e, "file.create.failed.message");
        }
    }

    @Override
    public FileWriteOutcome writeResource(@NotNull FileRoot root,
                                          @NotBlank String path,
                                          @NotNull InputStream content,
                                          boolean createFolders,
                                          @NotNull ConflictPolicy conflictPolicy) {
        root.requireModifiable();
        validateWritePath(root, path);
        // A closed project is reserved before the path is looked at, so the policy decides on the state it writes.
        lockIfClosed(root);
        try {
            var current = root.readFolder(null);
            var existing = findArtefactByPath(current, path);
            if (existing == null) {
                addFile(root, current, path, content, createFolders);
                return FileWriteOutcome.CREATED;
            }
            if (existing.isFolder()) {
                throw new ConflictException("file.path.is.folder.message", path);
            }
            if (skipsExisting(conflictPolicy, path)) {
                return FileWriteOutcome.KEPT;
            }
            return replaceFile(root, (AProjectResource) existing, path, content);
        } finally {
            unlockIfClosed(root);
        }
    }

    @Override
    public void createFolder(@NotNull FileRoot root, @NotBlank String path, boolean createParents) {
        root.requireModifiable();
        validateWritePath(root, path);
        lockForEditing(root, path);
        var folders = path.split("/");
        try {
            // The last folder is the one created, so only the folders holding it must exist.
            openFolders(root, root.readFolder(null), folders, folders.length - 1, createParents, PATH_NOT_FOLDER);
        } catch (ProjectException e) {
            throw failed(e, "file.create.failed.message");
        } finally {
            unlockIfClosed(root);
        }
    }

    @Override
    public void writeFolderAsZip(@NotNull FileRoot root, String path, @NotNull OutputStream out,
                                 String version) throws IOException {
        root.requireReadable();
        var folder = root.readFolder(version);
        // A blank path zips the whole project (the root folder), e.g. project export.
        AProjectArtefact artefact = StringUtils.isBlank(path) ? folder : findExistingArtefact(folder, path);
        if (!artefact.isFolder()) {
            throw new BadRequestException("file.base-path.not-folder.message", new Object[]{path});
        }
        requirePermission(artefact, BasePermission.READ);
        // An export of a project leaves its protected files out, as a deployment does.
        archiveSupport.writeZip((AProjectFolder) artefact, out, file -> isProtected(root, file.getInternalPath()));
    }

    @Override
    public UploadResult uploadArchive(@NotNull FileRoot root,
                                      @NotNull String path,
                                      @NotNull InputStream archive,
                                      boolean createParents,
                                      @NotNull ConflictPolicy conflictPolicy) throws IOException {
        root.requireModifiable();
        requireValidBase(path);
        return writeEntries(root, path, archiveSupport.readArchive(path, archive), createParents, conflictPolicy,
                uploadComment("Upload archive to ", path));
    }

    @Override
    public UploadResult uploadFiles(@NotNull FileRoot root,
                                    @NotNull String path,
                                    @NotNull List<UploadedFile> files,
                                    @NotNull ConflictPolicy conflictPolicy) {
        root.requireModifiable();
        requireValidBase(path);
        var entries = new ArrayList<FileEntry>();
        for (UploadedFile file : files) {
            String name = FilePaths.stripLeadingSlashes(StringUtils.trimToEmpty(file.name()).replace('\\', '/'));
            if (name.isEmpty()) {
                throw new BadRequestException("file.path.invalid.message");
            }
            String fullPath = FilePaths.join(path, name);
            entries.add(new FileEntry(fullPath, file.content()));
        }
        return writeEntries(root, path, entries, true, conflictPolicy, uploadComment("Upload files to ", path));
    }

    /**
     * Validates the target folder, unless it is the mount root. The permissions are checked file by file once the
     * mount is read.
     */
    private static void requireValidBase(String path) {
        if (!path.isEmpty()) {
            validateResourcePath(path);
        }
    }

    /**
     * Commits the entries to the mount as one changeset. Every entry path is validated first,
     * rejecting zip-slip and other unsafe names before anything is written.
     *
     * <p>For {@code FAIL}, {@code SKIP} and {@code OVERWRITE} the changeset only adds and
     * overwrites files, honoring the policy per entry; nothing is committed when every entry is
     * skipped. For {@code REPLACE} the base folder is made to contain exactly the uploaded
     * entries, and the user must be allowed to delete every file the replace removes. The user must be allowed to
     * write every file the upload replaces and to add files to every folder receiving a new one, as for
     * {@link #writeFiles}.
     *
     * <p>An entry at an ignored path or of a protected file is left out, as an uploaded project leaves it out. A
     * {@code REPLACE} keeps the protected files the base folder holds.
     *
     * @param createBase whether a base folder the mount does not hold is created; without it such a base folder
     *                   is refused
     * @return the paths that the upload writes or deletes, including workbooks that require formatting
     */
    private UploadResult writeEntries(FileRoot root,
                                      String basePath,
                                      List<FileEntry> uploaded,
                                      boolean createBase,
                                      ConflictPolicy conflictPolicy,
                                      String comment) {
        uploaded.forEach(entry -> validateResourcePath(entry.fullPath()));
        var entries = uploaded.stream().filter(entry -> isImported(root, entry.fullPath())).toList();
        if (conflictPolicy == ConflictPolicy.REPLACE && root instanceof ProjectFileRoot projectRoot
                && !projectRoot.writesThrough()) {
            var replacement = replacementPaths(projectRoot, basePath, entries);
            basePath = replacement.basePath();
            entries = replacement.entries();
            // Another program can add files after the project caches its file list.
            projectRoot.forgetFiles();
        }
        if (conflictPolicy == ConflictPolicy.REPLACE && entries.isEmpty()) {
            throw new BadRequestException("file.archive.empty.message");
        }
        // The files a closed project holds are read and written under one lock, so that the protected files a
        // replace gives back as they are cannot undo a change committed in between.
        lockIfClosed(root);
        try {
            var current = root.readFolder(null);
            if (!createBase && !basePath.isEmpty()) {
                var folders = basePath.split("/");
                requireReached(deepestFolder(current, folders, PATH_NOT_FOLDER), folders, folders.length);
            }
            return writeEntries(root, basePath, entries, conflictPolicy, comment, current);
        } finally {
            unlockIfClosed(root);
        }
    }

    private record Replacement(String basePath, List<FileEntry> entries) {
    }

    /** Use the stored names for both the folder to replace and the files to keep. */
    private Replacement replacementPaths(ProjectFileRoot root, String basePath, List<FileEntry> entries) {
        var local = root.getProject().getLocalFolder();
        if (local == null) {
            return new Replacement(basePath, entries);
        }
        try {
            var folder = local.toRealPath(LinkOption.NOFOLLOW_LINKS);
            var base = basePath.isEmpty() ? basePath : storedPath(folder, basePath);
            var result = new ArrayList<FileEntry>(entries.size());
            for (var entry : entries) {
                var name = storedPath(folder, entry.fullPath());
                if (name.equals(entry.fullPath())) {
                    result.add(entry);
                } else if (isImported(root, name)) {
                    result.add(new FileEntry(name, entry.data()));
                }
            }
            return new Replacement(base, result);
        } catch (IOException e) {
            throw new ConflictException(FILE_READ_FAILED).causedBy(e);
        }
    }

    /** Keep the stored spelling of existing folders even when the uploaded file is new. */
    private static String storedPath(Path folder, String path) throws IOException {
        var target = folder.resolve(path).normalize();
        if (!target.startsWith(folder) || target.equals(folder)) {
            throw new BadRequestException("file.path.invalid.message");
        }
        var existing = folder;
        for (var part : folder.relativize(target)) {
            var next = existing.resolve(part);
            if (Files.isSymbolicLink(next)) {
                throw new BadRequestException("file.path.invalid.message");
            }
            if (Files.notExists(next, LinkOption.NOFOLLOW_LINKS)) {
                break;
            }
            existing = next;
        }
        var stored = existing.toRealPath(LinkOption.NOFOLLOW_LINKS).resolve(existing.relativize(target));
        return FileNameFormatter.normalizePath(folder.relativize(stored));
    }

    private UploadResult writeEntries(FileRoot root,
                                      String basePath,
                                      List<FileEntry> entries,
                                      ConflictPolicy conflictPolicy,
                                      String comment,
                                      AProjectFolder current) {
        var written = new LinkedHashMap<String, byte[]>();
        for (FileEntry entry : entries) {
            if (!isEntrySkipped(current, entry, conflictPolicy)) {
                // An upload brings its own files with it - the libraries a descriptor names among them - so
                // its descriptor is not checked against the working copy the upload is about to replace.
                verifyFileContent(FilePaths.name(entry.fullPath()), entry.data());
                written.put(entry.fullPath(), entry.data());
            }
        }
        requireWritable(current, written.keySet());
        var replace = conflictPolicy == ConflictPolicy.REPLACE;
        var deleted = new ArrayList<String>();
        var kept = replace ? keptOnReplace(root, current, basePath, written.keySet(), deleted)
                : List.<AProjectArtefact>of();
        var workingCopy = root instanceof ProjectFileRoot projectRoot && !projectRoot.writesThrough();
        if (workingCopy) {
            written.entrySet().removeIf(entry -> !uploadFormatting.formats(List.of(entry.getKey()))
                    && hasSameContent(current, entry.getKey(), entry.getValue()));
        }
        var items = new ArrayList<FileItem>();
        formatted(root, current, basePath, written, replace)
                .forEach((path, data) -> items.add(new FileItem(path, new ByteArrayInputStream(data))));
        if (replace && !workingCopy) {
            for (var file : kept) {
                items.add(new FileItem(file.getInternalPath(), new ByteArrayInputStream(contentOf(file))));
            }
            root.writeBatch(basePath, items, ChangesetType.FULL, comment);
        } else {
            // A full changeset would delete the identical files that we skipped.
            deleted.forEach(path -> items.add(new FileItem(path, null)));
            if (!items.isEmpty()) {
                root.writeBatch(basePath, items, ChangesetType.DIFF, comment);
            }
        }
        return new UploadResult(List.copyOf(written.keySet()), List.copyOf(deleted));
    }

    private static boolean hasSameContent(AProjectFolder current, String path, byte[] data) {
        if (!(findArtefactByPath(current, path) instanceof AProjectResource file)) {
            return false;
        }
        try {
            return hasSameContent(file, new ByteArrayInputStream(data));
        } catch (IOException | ProjectException e) {
            throw new ConflictException(FILE_READ_FAILED).causedBy(e);
        }
    }

    /**
     * The content of a file written into a closed project, formatted as an upload is: see
     * {@link #formatted(FileRoot, AProjectFolder, String, Map, boolean)}. Content that is not formatted is passed on
     * as it is, never buffered.
     */
    private InputStream formatted(FileRoot root, String path, InputStream content) throws IOException {
        if (!isClosedProject(root) || !uploadFormatting.formats(List.of(path))) {
            return content;
        }
        var formatted = formatted(root, root.readFolder(null), "", Map.of(path, content.readAllBytes()), false);
        return new ByteArrayInputStream(formatted.get(path));
    }

    /**
     * The files an upload writes, each {@code .xlsx} one formatted with the OpenL table style when it goes straight
     * to the design repository: the upload is formatted in a stage before its one commit. An opened project is
     * formatted once the upload is written to its working copy, as the session compiles it, so its files are passed
     * on as they are, and so are the files of a repository mount.
     */
    private Map<String, byte[]> formatted(FileRoot root, AProjectFolder current, String basePath,
                                          Map<String, byte[]> files, boolean replace) {
        return isClosedProject(root) ? uploadFormatting.formatStaged(current, basePath, files, replace) : files;
    }

    private static boolean isClosedProject(FileRoot root) {
        return root instanceof ProjectFileRoot projectRoot && !projectRoot.getProject().isOpened();
    }

    /**
     * Applies the per-entry conflict policy to an entry whose target file already exists, as
     * {@link #skipsExisting} does. An entry whose target is not there is never skipped.
     */
    private boolean isEntrySkipped(AProjectFolder current, FileEntry entry, ConflictPolicy conflictPolicy) {
        return findArtefactByPath(current, entry.fullPath()) != null
                && skipsExisting(conflictPolicy, entry.fullPath());
    }

    /**
     * Applies the conflict policy to a file that already exists: reports a conflict for {@code FAIL},
     * skips the write for {@code SKIP}, and lets it replace the file for {@code OVERWRITE} and {@code REPLACE}.
     */
    private static boolean skipsExisting(ConflictPolicy conflictPolicy, String path) {
        return switch (conflictPolicy) {
            case FAIL -> throw new ConflictException("file.archive.entry.exists.message", path);
            case SKIP -> true;
            case OVERWRITE, REPLACE -> false;
        };
    }

    /**
     * The protected files under the base folder, which a full replace of it keeps, after verifying the user may
     * delete every file the replace removes: the other files under the base folder that are not part of the upload.
     *
     * <p>An upload that puts a file under a protected file the replace keeps, such as {@code pom.xml/a.txt}, is
     * refused before anything is written.
     */
    private List<AProjectArtefact> keptOnReplace(FileRoot root,
                                                 AProjectFolder current,
                                                 String basePath,
                                                 Set<String> uploaded,
                                                 List<String> deleted) {
        AProjectArtefact base = basePath.isEmpty() ? current : findArtefactByPath(current, basePath);
        if (!(base instanceof AProjectFolder folder)) {
            return List.of();
        }
        var kept = new ArrayList<AProjectArtefact>();
        for (var file : folder.filesUnder()) {
            var path = file.getInternalPath();
            if (isProtected(root, path)) {
                kept.add(file);
            } else if (!uploaded.contains(path)) {
                requirePermission(file, BasePermission.DELETE);
                deleted.add(path);
            }
        }
        for (var file : kept) {
            var under = file.getInternalPath() + "/";
            if (uploaded.stream().anyMatch(path -> path.startsWith(under))) {
                throw new ConflictException(PATH_NOT_FOLDER, file.getInternalPath());
            }
        }
        return kept;
    }

    private static byte[] contentOf(AProjectArtefact file) {
        try (var content = ((AProjectResource) file).getContent()) {
            return content.readAllBytes();
        } catch (IOException | ProjectException e) {
            throw new ConflictException(FILE_READ_FAILED).causedBy(e);
        }
    }

    private static String uploadComment(String action, String path) {
        return action + (path.isEmpty() ? "repository root" : path);
    }

    // The finally block releases the project lock, which is not an AutoCloseable resource.
    @SuppressWarnings("java:S2093")
    @Override
    public void writeFiles(@NotNull FileRoot root,
                           @NotNull Map<String, byte[]> written,
                           @NotNull Collection<String> deleted,
                           @NotBlank String comment) {
        root.requireModifiable();
        lockIfClosed(root);
        try {
            var current = root.readFolder(null);
            written.keySet().forEach(path -> validateWritePath(root, path));
            requireWritable(current, written.keySet());
            var items = new ArrayList<FileItem>();
            written.forEach((path, content) -> {
                validateContent(root, path, content, written.keySet());
                items.add(new FileItem(path, new ByteArrayInputStream(content)));
            });
            for (var path : deleted) {
                items.addAll(checkedDeletes(current, path, written.keySet()));
            }
            if (!items.isEmpty()) {
                root.writeBatch("", items, ChangesetType.DIFF, comment);
            }
        } finally {
            unlockIfClosed(root);
        }
    }

    /**
     * Verifies the user may write the files at the paths: replace a file standing at one, or add one to the
     * deepest folder of its path the mount holds. A folder receiving several files is asked about once.
     *
     * <p>A folder standing at a path cannot be written as a file.
     */
    private void requireWritable(AProjectFolder current, Collection<String> paths) {
        var receiving = new LinkedHashSet<AProjectFolder>();
        for (var path : paths) {
            var found = findArtefactByPath(current, path);
            if (found == null) {
                var folders = FilePaths.parentFolders(path);
                receiving.add(deepestFolder(current, folders, PATH_NOT_FOLDER).folder());
            } else if (found.isFolder()) {
                throw new ConflictException("file.create.failed.message");
            } else {
                requirePermission(found, BasePermission.WRITE);
            }
        }
        receiving.forEach(folder -> requirePermission(folder, BasePermission.CREATE));
    }

    /**
     * The deepest of the nested folders the mount holds, and how many of them lead to it.
     *
     * <p>A file standing where a folder is named is refused.
     *
     * @param current a folder of the mount as it is read, with its files in their folders
     * @param folders the names of the nested folders, from the outermost one
     */
    private Reached deepestFolder(AProjectFolder current, String[] folders, String conflictMessageKey) {
        var folder = current;
        var depth = 0;
        while (depth < folders.length) {
            var artefact = findArtefactByPath(folder, folders[depth]);
            if (artefact == null) {
                break;
            }
            if (!artefact.isFolder()) {
                throw new ConflictException(conflictMessageKey, artefact.getInternalPath());
            }
            folder = (AProjectFolder) artefact;
            depth++;
        }
        return new Reached(folder, depth);
    }

    /**
     * Refuses a path whose outer folders the mount does not hold.
     *
     * @param required how many of the outer folders must exist
     * @throws NotFoundException naming the first required folder that is missing
     */
    private static void requireReached(Reached reached, String[] folders, int required) {
        if (reached.depth() < required) {
            throw new NotFoundException("file.parent.not.found.message", folders[reached.depth()]);
        }
    }

    /** Where a walk down a path stopped: the folder it reached, and how many folders of the path lead to it. */
    private record Reached(AProjectFolder folder, int depth) {
    }

    /**
     * The files a batch deletes at the path, each checked for the user's permission to delete it: the file
     * there, or every file under the folder there that the same batch does not write again. A path that holds
     * nothing deletes nothing.
     */
    private List<FileItem> checkedDeletes(AProjectFolder current, String path, Collection<String> written) {
        validateExistingPath(path);
        List<AProjectArtefact> removed = switch (findArtefactByPath(current, path)) {
            case null -> List.of();
            case AProjectFolder folder -> folder.filesUnder();
            case AProjectArtefact file -> List.of(file);
        };
        var items = new ArrayList<FileItem>();
        for (var file : removed) {
            if (!written.contains(file.getInternalPath())) {
                requirePermission(file, BasePermission.DELETE);
                items.add(new FileItem(file.getInternalPath(), null));
            }
        }
        return items;
    }

    @Override
    public List<FsNode> search(@NotNull FileRoot root, @NotNull FileSearchQuery query) {
        return searchSupport.search(root, query);
    }

    /**
     * Deletes the source artefact. If deletion fails, rolls back by removing the already-copied resource.
     */
    private void deleteSourceOrRollback(AProjectArtefact source,
                                        AProjectFolder targetFolder,
                                        String fileName,
                                        String destinationPath) throws ProjectException {
        try {
            source.delete();
        } catch (ProjectException deleteEx) {
            try {
                targetFolder.getArtefact(fileName).delete();
            } catch (ProjectException rollbackEx) {
                log.error("Failed to rollback copied resource '{}' after move failure", destinationPath, rollbackEx);
            }
            throw deleteEx;
        }
    }

    /**
     * Checks that the user has the specified permission on the artefact.
     */
    private void requirePermission(AProjectArtefact artefact, Permission permission) {
        if (!aclProjectsHelper.hasPermission(artefact, permission)) {
            throw new ForbiddenException("default.message");
        }
    }

    /**
     * Refuses to delete or move the {@code rules.xml} at the root of a project that is found by it only: in a
     * repository with folders, while folders are not found as projects by their Excel files. Without it, the folder is
     * no longer a project once the change is saved.
     */
    private void keepDescriptor(FileRoot root, String path) {
        if (!detectProjectsByExcelFiles && root instanceof ProjectFileRoot projectRoot
                && ProjectDescriptor.FILE_NAME.equals(FilePaths.trimSlashes(path))) {
            var repository = projectRoot.getProject().getDesignRepository();
            if (repository != null && repository.supports().folders()) {
                throw new ConflictException("file.descriptor.required.message");
            }
        }
    }

    /**
     * Refuses a deletion that leaves the files no longer making a project, when the user may not delete the project.
     *
     * <p>Such a project is gone from the design repository. The deletion reaches the design repository at once for a
     * closed project and for a project edited in place, so it would delete the project. An opened project is checked
     * when it is saved instead: its working copy may lack those files until then.
     *
     * @param writtenThrough the mount of the project when its changes reach the design repository at once, or
     *                       {@code null} for any other mount, which is not checked here
     */
    private void keepProject(@Nullable ProjectFileRoot writtenThrough,
                             AProjectFolder current,
                             AProjectArtefact deleted) {
        if (writtenThrough == null) {
            return;
        }
        var removed = deleted.isFolder() ? new HashSet<>(((AProjectFolder) deleted).filesUnder()) : Set.of(deleted);
        var left = current.filesUnder().stream().filter(file -> !removed.contains(file)).toList();
        var project = writtenThrough.getProject();
        if (!ProjectDiscovery.isFound(left, project.getDesignRepository(), detectProjectsByExcelFiles)
                && !aclProjectsHelper.hasPermission(project, BasePermission.DELETE)) {
            throw new ConflictException("file.delete.deletes.project.message");
        }
    }

    /**
     * The key the deletions of a project are made one after the other by. It names where the project is stored, so it
     * stays the same however often the project is read again.
     */
    private static String deletesKey(RulesProject project) {
        var design = project.getDesignRepository();
        return (design == null ? "" : design.getId()) + ':' + project.getBranch() + ':' + project.getFolderPath();
    }

    /** The project mount whose changes reach the design repository at once, or {@code null} for any other mount. */
    private static @Nullable ProjectFileRoot writtenThrough(FileRoot root) {
        return root instanceof ProjectFileRoot projectRoot && projectRoot.writesThrough() ? projectRoot : null;
    }

    /**
     * Reserves a mount for a modification of the given paths, so a lock conflict is reported
     * precisely before anything is written.
     *
     * <p>A project mount reserves its whole project for editing; the paths play no role. A
     * repository mount verifies that no project owning one of the paths is locked by another
     * user; the write itself is not serialized, matching direct repository commits.
     *
     * @throws ConflictException when an affected project is locked by another user
     */
    private static void lockForEditing(FileRoot root, String... paths) {
        if (root instanceof ProjectFileRoot projectRoot) {
            projectRoot.lockForEditing();
        } else if (root instanceof RepoFileRoot repoRoot) {
            repoRoot.requireUnlocked(List.of(paths));
        }
    }

    /**
     * Reserves a closed project before the artefacts of a modification are resolved: its state
     * lives in the design repository, which other users change in parallel, so the resolved
     * artefacts must not change until the modification ends. An opened project is resolved from
     * the user's own working copy and is locked later, after validation.
     *
     * @throws ConflictException when the project is locked by another user
     */
    private static void lockIfClosed(FileRoot root) {
        if (root instanceof ProjectFileRoot projectRoot) {
            projectRoot.lockIfClosed();
        }
    }

    /**
     * Releases the edit lock of a project-backed mount when the modification leaves nothing for it
     * to guard: a closed project is committed directly to the design repository, so it must not
     * stay locked. An opened project keeps the lock until it is saved or closed.
     */
    private static void unlockIfClosed(FileRoot root) {
        if (root instanceof ProjectFileRoot projectRoot) {
            projectRoot.unlockIfClosed();
        }
    }

    /** Waits for the writes based on a version that came first, when this write is based on one too. */
    private void lockIfVersioned(@Nullable String expectedVersion) {
        if (expectedVersion != null) {
            versionedWrites.lock();
        }
    }

    private void unlockIfVersioned(@Nullable String expectedVersion) {
        if (expectedVersion != null) {
            versionedWrites.unlock();
        }
    }

    /**
     * Refuses a write based on another version of the file than the one it has now: the file changed since the client
     * read it, on disk or through another client, and the write would overwrite that change. A write that names no
     * version is not compared.
     */
    private void refuseOutdated(AProjectResource resource, String path, @Nullable String expectedVersion) {
        if (expectedVersion != null && !expectedVersion.equals(getVersion(resource))) {
            throw new PreconditionFailedException("file.changed.since.read.message", path);
        }
    }

    /**
     * Validates path, locates a file artefact, and verifies it exists and is not a folder.
     */
    private AProjectResource findFileArtefact(AProjectFolder root, String path) {
        validateExistingPath(path);
        var found = findArtefactByPath(root, path);
        if (found == null || found.isFolder()) {
            throw new NotFoundException("file.not.found.message");
        }
        return (AProjectResource) found;
    }

    /**
     * Validates the path and locates an artefact, which may be a file or a folder.
     *
     * @throws BadRequestException if the path is invalid
     * @throws NotFoundException   if nothing exists at the path
     */
    private AProjectArtefact findExistingArtefact(AProjectFolder root, String path) {
        validateExistingPath(path);
        var found = findArtefactByPath(root, path);
        if (found == null) {
            throw new NotFoundException("file.not.found.message");
        }
        return found;
    }

    /**
     * Rejects copying or moving a folder into itself or into one of its own descendants.
     * Such a destination would otherwise cause the recursive copy to never finish.
     */
    private static void requireNotPlacedIntoItself(AProjectArtefact source,
                                                   String sourcePath,
                                                   String destinationPath,
                                                   String messageKey) {
        if (source.isFolder()
                && (destinationPath.equals(sourcePath) || destinationPath.startsWith(sourcePath + "/"))) {
            throw new ConflictException(messageKey, sourcePath);
        }
    }

    /**
     * Refuses a copy or a move onto a path that holds a file or a folder already, before anything is written: a
     * folder copied there would be merged into the one standing there, or copied only in part.
     */
    private static void requireFree(AProjectFolder current, String destinationPath, String messageKey) {
        if (findArtefactByPath(current, destinationPath) != null) {
            throw new ConflictException(messageKey);
        }
    }

    /**
     * Copies an artefact into the target folder under the given name. A file is copied by
     * content. A folder is replicated together with all of its descendants.
     */
    private void copyArtefact(AProjectArtefact source, AProjectFolder targetFolder, String name)
            throws ProjectException, IOException {
        if (source.isFolder()) {
            var created = targetFolder.addFolder(name);
            for (AProjectArtefact child : ((AProjectFolder) source).getArtefacts()) {
                copyArtefact(child, created, child.getName());
            }
        } else {
            try (var content = ((AProjectResource) source).getContent()) {
                targetFolder.addResource(name, content);
            }
        }
    }

    /**
     * Resolves the parent folders of the given path within the mount, optionally creating the missing
     * ones. Checks CREATE permission on the deepest existing folder.
     *
     * @param current            the mount as it is read now
     * @param fullPath           full resource path including file name
     * @param createMissing      if {@code true}, create missing parent folders;
     *                           if {@code false}, throw {@link NotFoundException} for the first missing one
     * @param conflictMessageKey error message key when a path segment is not a folder
     * @return the writable parent folder where the resource should be placed
     */
    private AProjectFolder resolveOrCreateFolders(FileRoot root,
                                                  AProjectFolder current,
                                                  String fullPath,
                                                  boolean createMissing,
                                                  String conflictMessageKey) throws ProjectException {
        var folders = FilePaths.parentFolders(fullPath);
        return openFolders(root, current, folders, folders.length, createMissing, conflictMessageKey);
    }

    /**
     * Opens the nested folders in the writable state of the mount, creating the ones it does not hold.
     * Checks CREATE permission on the deepest existing folder.
     *
     * <p>The folders the mount already holds are found in its current state, so an existing folder is
     * opened whether or not missing folders may be created. The writable state of a project lists its
     * files by their paths, not in their folders, so each folder is opened there by its name.
     *
     * @param current            the mount as it is read now
     * @param folders            the names of the nested folders, from the outermost one
     * @param required           how many of the outer folders must exist when missing ones are not created
     * @param createMissing      if {@code false}, throw {@link NotFoundException} for the first required
     *                           folder that is missing
     * @param conflictMessageKey error message key when a file stands where a folder is named
     * @return the innermost folder
     */
    private AProjectFolder openFolders(FileRoot root,
                                       AProjectFolder current,
                                       String[] folders,
                                       int required,
                                       boolean createMissing,
                                       String conflictMessageKey) throws ProjectException {
        var reached = deepestFolder(current, folders, conflictMessageKey);
        if (!createMissing) {
            requireReached(reached, folders, required);
        }
        requirePermission(reached.folder(), BasePermission.CREATE);
        var folder = root.writeFolder();
        for (var name : folders) {
            // A file standing where a folder is named was refused above.
            folder = folder.hasArtefact(name) ? (AProjectFolder) folder.getArtefact(name) : folder.addFolder(name);
        }
        return folder;
    }

    /**
     * Validates the content written to a path.
     *
     * <p>The project descriptor of a project is checked for settings the engine cannot use. Any
     * other file is checked against the format its extension promises.
     *
     * @return a stream positioned at the beginning (after validation), to be closed by the caller
     */
    private InputStream validateContent(FileRoot root, String path, InputStream content) throws IOException {
        var project = descriptorOwner(root, path);
        if (project != null) {
            return validateDescriptor(project, content);
        }
        return verifyFileContent(fileName(path), content);
    }

    /**
     * Validates the content a batch writes to a path, as a write of that file alone validates it, with the other
     * files of the batch taken as held by the project.
     */
    private void validateContent(FileRoot root, String path, byte[] content, Collection<String> writtenWith) {
        var project = descriptorOwner(root, path);
        if (project != null) {
            checkDescriptor(project, content, writtenWith);
        } else {
            verifyFileContent(fileName(path), content);
        }
    }

    /** The project whose descriptor the path names, or {@code null} where it names any other file. */
    private static @Nullable ProjectFileRoot descriptorOwner(FileRoot root, String path) {
        return root instanceof ProjectFileRoot projectRoot
                && ProjectDescriptor.FILE_NAME.equals(FilePaths.trimSlashes(path)) ? projectRoot : null;
    }

    /** The name of the file the path names. The path arrives as the request wrote it, surrounding slashes and all. */
    private static String fileName(String path) {
        return FilePaths.name(FilePaths.trimSlashes(path));
    }

    /**
     * Reads the project descriptor written to a project in full, and checks it.
     *
     * @return a stream positioned at the beginning (after validation)
     */
    private InputStream validateDescriptor(ProjectFileRoot root, InputStream content) {
        byte[] declared;
        // The content is read in full, so the stream the caller opened is closed here rather than by the write.
        try (content) {
            declared = content.readNBytes(MAX_DESCRIPTOR_SIZE + 1);
        } catch (IOException e) {
            throw new BadRequestException("file.content.invalid.message");
        }
        checkDescriptor(root, declared, List.of());
        return new ByteArrayInputStream(declared);
    }

    /**
     * Validates the project descriptor written to a project against the one the project stores.
     *
     * <p>A descriptor that is not well-formed XML is written as it is, so a broken file can always be
     * replaced by a fixed one. One larger than a descriptor can be is refused instead of written
     * unchecked.
     *
     * @param writtenWith mount-relative paths of the files written together with the descriptor
     */
    private void checkDescriptor(ProjectFileRoot root, byte[] declared, Collection<String> writtenWith) {
        if (declared.length > MAX_DESCRIPTOR_SIZE) {
            throw new BadRequestException("file.descriptor.too-large.message");
        }
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(declared));
        if (descriptor != null) {
            validationProvider.validate(descriptor,
                    ProjectDescriptorValidator.forProject(root.getProject(), storedDescriptor(root), writtenWith));
        }
    }

    /**
     * The descriptor the project stores now, or {@code null} when it has none or cannot be read.
     */
    private @Nullable ProjectDescriptor storedDescriptor(FileRoot root) {
        var artefact = findArtefactByPath(root.readFolder(null), ProjectDescriptor.FILE_NAME);
        if (!(artefact instanceof AProjectResource resource)) {
            return null;
        }
        try (var content = resource.getContent()) {
            return ProjectDescriptor.read(content);
        } catch (ProjectException | IOException e) {
            // Without the stored settings the write is checked as if it introduced all of them, so the
            // failure is worth reporting: it is what a rejection of an untouched setting would come from.
            log.warn("Failed to read the stored '{}'.", ProjectDescriptor.FILE_NAME, e);
            return null;
        }
    }

    /**
     * Verifies that the uploaded content arrived complete and in the format its extension promises.
     *
     * <p>A workbook or an archive is checked against the structure the format records about itself,
     * so content that was cut short is refused instead of being stored as a rule module nobody can
     * open. A file of any other type is written as it arrives.
     *
     * @return a stream of the verified content, positioned at the beginning; it must be closed by
     * the caller, because a verified stream holds a temporary copy of the content
     */
    private InputStream verifyFileContent(String fileName, InputStream content) throws IOException {
        try {
            return FileIntegrityValidator.verify(fileName, content);
        } catch (FileIntegrityValidator.InvalidContentException e) {
            throw FileIntegrityValidator.damagedContent(fileName, e);
        }
    }

    /**
     * Verifies content already held in memory. Unlike {@link #verifyFileContent(String, InputStream)}
     * it needs no temporary copy, so nothing is left for the caller to close.
     */
    private void verifyFileContent(String fileName, byte[] content) {
        try {
            FileIntegrityValidator.verify(fileName, content);
        } catch (IOException e) {
            throw FileIntegrityValidator.damagedContent(fileName, e);
        }
    }

    /**
     * The failure of a write as the client is told about it.
     *
     * <p>A file another program holds open, as Excel does on Windows, or a read-only one is told as locked, naming
     * the file: the client closes it there and repeats the write. Any other failure is told by the given code.
     */
    private static RestRuntimeException failed(Exception e, String code) {
        var locked = ExceptionUtils.throwableOfType(e, FileLockedException.class);
        return locked == null ? new ConflictException(code).causedBy(e) : new LockedException("file.locked.message",
                locked.getFileName());
    }

    /**
     * Validates the path of a file or folder to create.
     *
     * <p>The refusal says why: the path holds a name reserved by Windows, or a character or a name no file system
     * of the supported platforms takes.
     *
     * @throws BadRequestException if the path is invalid
     */
    static void validateResourcePath(String path) {
        validateExistingPath(path);
        var reserved = NameChecker.findReservedName(path);
        if (reserved != null) {
            throw new BadRequestException("file.path.reserved.message", new Object[]{reserved});
        }
    }

    /**
     * Validates the path of a file or folder that is read, moved or deleted.
     *
     * <p>A name reserved by Windows is accepted: such a file may already be in the repository, and it must stay
     * reachable to be renamed or removed.
     *
     * @throws BadRequestException if the path holds a forbidden character or name
     */
    static void validateExistingPath(String path) {
        try {
            NameChecker.validateExistingPath(path);
        } catch (IOException e) {
            throw new BadRequestException("file.path.forbidden.message",
                    new Object[]{NameChecker.FORBIDDEN_CHARS_STRING});
        }
    }

    /**
     * Validates the path a write names, and refuses a path the repositories ignore: a file written there would never
     * reach the repository.
     *
     * @throws BadRequestException if the path is invalid
     * @throws ForbiddenException  if the path is ignored
     */
    private void validateWritePath(FileRoot root, String path) {
        validateResourcePath(path);
        if (isIgnored(root, path)) {
            throw new ForbiddenException("file.path.ignored.message", path);
        }
    }

    private boolean isIgnored(FileRoot root, String path) {
        return ignoredPaths.matches(root.repositoryPathOf(path));
    }

    /** Whether a file is a protected file of the project the mount is: an export and an import leave it out. */
    private boolean isProtected(FileRoot root, String path) {
        return root.isProject() && projectFiles.isProtected(path);
    }

    /** Whether an upload writes a file: neither ignored nor protected. */
    private boolean isImported(FileRoot root, String path) {
        return !isProtected(root, path) && !isIgnored(root, path);
    }

    private static @Nullable AProjectArtefact findArtefactByPath(AProjectFolder rootFolder, String path) {
        var segments = path.split("/");
        AProjectArtefact current = rootFolder;
        for (String segment : segments) {
            if (!current.isFolder()) {
                return null;
            }
            try {
                current = ((AProjectFolder) current).getArtefact(segment);
            } catch (ProjectException e) {
                return null;
            }
        }
        return current;
    }

    private List<FsNode> buildNested(FileRoot root,
                                       AProjectFolder rootFolder,
                                       Predicate<AProjectArtefact> filter) {
        var builtChildren = new IdentityHashMap<AProjectFolder, List<FsNode>>();
        record Frame(AProjectFolder folder, boolean expanded) {}

        var stack = new ArrayDeque<Frame>();
        stack.push(new Frame(rootFolder, false));

        while (!stack.isEmpty()) {
            var frame = stack.pop();
            var folder = frame.folder();

            if (!frame.expanded()) {
                stack.push(new Frame(folder, true));
                for (var artefact : folder.getArtefacts()) {
                    if (artefact.isFolder()) {
                        stack.push(new Frame((AProjectFolder) artefact, false));
                    }
                }
            } else {
                var children = buildNestedChildren(root, folder, filter, builtChildren);
                children.sort(FileNodeMapper.NODE_COMPARATOR);
                builtChildren.put(folder, children);
            }
        }

        return builtChildren.getOrDefault(rootFolder, List.of());
    }

    private List<FsNode> buildNestedChildren(FileRoot root,
                                               AProjectFolder folder,
                                               Predicate<AProjectArtefact> filter,
                                               IdentityHashMap<AProjectFolder, List<FsNode>> builtChildren) {
        var out = new ArrayList<FsNode>();
        for (var artefact : folder.getArtefacts()) {
            if (!artefact.isFolder()) {
                if (filter.test(artefact)) {
                    out.add(resourceMapper.map(artefact, root));
                }
                continue;
            }
            var childChildren = builtChildren.getOrDefault(artefact, List.of());
            if (filter.test(artefact) || !childChildren.isEmpty()) {
                var mapped = resourceMapper.map(artefact, root);
                if (mapped instanceof FolderNode fr && !childChildren.isEmpty()) {
                    // childChildren was already sorted when it was stored, so no need to sort again.
                    mapped = fr.withChildren(childChildren);
                }
                out.add(mapped);
            }
        }
        return out;
    }

    private static AProjectFolder resolveBaseFolder(AProjectFolder folder, FileCriteriaQuery query) {
        if (StringUtils.isBlank(query.basePath())) {
            return folder;
        }
        if (findArtefactByPath(folder, query.basePath()) instanceof AProjectFolder base) {
            return base;
        }
        throw new BadRequestException("file.base-path.not-folder.message", new Object[]{query.basePath()});
    }

    /**
     * Builds a filter predicate based on the query criteria and ACL permissions.
     * The filter is applied before mapping to DTO to minimize overhead.
     */
    private Predicate<AProjectArtefact> buildFilterCriteria(FileCriteriaQuery query) {
        Predicate<AProjectArtefact> filter = artefact -> true;

        // Folders only filter
        if (query.foldersOnly()) {
            filter = filter.and(AProjectArtefact::isFolder);
        }

        // Name pattern filter (case-insensitive contains)
        if (StringUtils.isNotBlank(query.namePattern())) {
            var pattern = query.namePattern().toLowerCase(Locale.ROOT);
            filter = filter.and(artefact -> artefact.getName().toLowerCase(Locale.ROOT).contains(pattern));
        }

        // Extension filter (only applies to files, folders always pass to preserve tree structure)
        if (!query.extensions().isEmpty()) {
            Set<String> normalizedExtensions = query.extensions().stream()
                    .map(ext -> ext.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet());
            filter = filter.and(artefact -> {
                if (artefact.isFolder()) {
                    return true; // Folders always pass extension filter
                }
                var ext = FileUtils.getExtension(artefact.getName());
                return ext != null && normalizedExtensions.contains(ext.toLowerCase(Locale.ROOT));
            });
        }

        // permissions filter must always be the last to minimize effort on ACL because it's quite expensive
        return filter.and(artefact -> aclProjectsHelper.hasPermission(artefact, BasePermission.READ));
    }

    /**
     * Builds a flat list of resources using iterative queue-based traversal.
     */
    private List<FsNode> buildFlatList(FileRoot root,
                                         AProjectFolder rootFolder,
                                         Predicate<AProjectArtefact> filter,
                                         boolean recursive) {
        var result = new ArrayList<FsNode>();

        var queue = new ArrayDeque<AProjectFolder>();
        queue.add(rootFolder);

        while (!queue.isEmpty()) {
            var folder = queue.poll();
            for (AProjectArtefact artefact : folder.getArtefacts()) {
                if (filter.test(artefact)) {
                    result.add(resourceMapper.map(artefact, root));
                }

                if (recursive && artefact.isFolder()) {
                    queue.add((AProjectFolder) artefact);
                }
            }
        }

        result.sort(FileNodeMapper.NODE_COMPARATOR);
        return result;
    }


}
