package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.ProjectFiles;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.LockedException;
import org.openl.studio.common.exception.PreconditionFailedException;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.common.validation.FileIntegrityValidator;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.projects.validator.ProjectStateValidator;
import org.openl.util.FileLockedException;
import org.openl.util.FileUtils;
import org.openl.util.HashingUtils;

/**
 * A write of a file names the version of the file it is based on, and a write over a file changed since is refused:
 * nothing is written, so the change made since stays.
 */
class ProjectFilesVersionTest {

    private Repository repository;
    private RulesProject project;
    private ProjectFileRoot root;
    private ProjectFilesServiceImpl service;
    private AProjectResource file;

    @BeforeEach
    void init() throws IOException {
        repository = mock(Repository.class);
        project = mock(RulesProject.class);
        when(project.getRepository()).thenReturn(repository);
        when(project.getFolderPath()).thenReturn("Project1");
        when(project.isOpened()).thenReturn(true);

        var acl = mock(AclProjectsHelper.class);
        when(acl.hasPermission(any(AProject.class), any())).thenReturn(true);
        when(acl.hasPermission(any(AProjectArtefact.class), any())).thenReturn(true);
        root = new ProjectFileRoot(project, acl, mock(ProjectStateValidator.class),
                mock(ProjectFileLookupService.class), () -> new UserInfo("user1"), mock(DesignTimeRepository.class));
        service = new ProjectFilesServiceImpl(acl, mock(FileNodeMapper.class), mock(FileSearchSupport.class),
                new FileArchiveSupport(acl), mock(ProjectDescriptorCleaner.class),
                new BeanValidationProvider(List.of()), new UploadFormatting(mock(TableFormatting.class)),
                IgnoredPaths.of(null), ProjectFiles.of(null, null), false);

        var fileData = new FileData();
        fileData.setName("Project1/data.txt");
        file = new AProjectResource(project, repository, fileData);
        when(project.getArtefacts()).thenReturn(List.of(file));
        when(repository.read("Project1/data.txt")).thenAnswer(call -> new FileItem(fileData, content("on disk")));
        when(repository.save(any(FileData.class), any(InputStream.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void aPlainTextReplacementHasTheSameTemporaryCopyLimitAsAWorkbook() throws Exception {
        var upload = content("oversized");
        var limit = FileIntegrityValidator.MAX_BUFFERED_BYTES;
        var tooLarge = mock(FileUtils.ContentTooLargeException.class);
        when(tooLarge.getMaxBytes()).thenReturn(limit);
        try (var files = mockStatic(FileUtils.class)) {
            files.when(() -> FileUtils.copyToPrivateTempFile(upload, "openl-verify", null, limit))
                    .thenThrow(tooLarge);

            var error = assertThrows(BadRequestException.class,
                    () -> service.updateResource(root, "data.txt", upload));

            assertEquals("openl.error.400.file.content.too-large.message", error.getErrorCode());
            verify(project, never()).tryLockOrThrow();
        }
    }

    @Test
    void aTemporaryDiskFailureIsAnUpdateFailure() throws Exception {
        var upload = content("edited");
        var failure = new IOException("disk full");
        try (var files = mockStatic(FileUtils.class)) {
            files.when(() -> FileUtils.copyToPrivateTempFile(upload, "openl-verify", null,
                    FileIntegrityValidator.MAX_BUFFERED_BYTES)).thenThrow(failure);

            var error = assertThrows(ConflictException.class, () -> service.updateResource(root, "data.txt", upload));

            assertEquals("openl.error.409.file.update.failed.message", error.getErrorCode());
            assertSame(failure, ExceptionUtils.getRootCause(error));
            verify(project, never()).tryLockOrThrow();
        }
    }

    @Test
    void overwritingWithIdenticalBytesKeepsTheFile() throws IOException {
        var outcome = service.writeResource(root, "data.txt", content("on disk"), false, ConflictPolicy.OVERWRITE);

        assertEquals(FileWriteOutcome.KEPT, outcome);
        verify(repository, never()).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void identicalContentNeedsNeitherALockNorAWrite() throws Exception {
        service.updateResource(root, "data.txt", content("on disk"), service.getVersion(file));

        verify(project, never()).tryLockOrThrow();
        verify(repository, never()).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void theVersionOfAFileIsADigestOfItsContent() throws IOException {
        assertEquals(HashingUtils.sha256Hex(content("on disk")), service.getVersion(file));
        assertNotEquals(HashingUtils.sha256Hex(content("read before")), service.getVersion(file));
    }

    @Test
    void aReadFailurePreventsTheReplacement() throws IOException {
        var failure = new IOException("disk error");
        when(repository.read("Project1/data.txt")).thenThrow(failure);

        var upload = content("edited");
        var error = assertThrows(ConflictException.class,
                () -> service.updateResource(root, "data.txt", upload));

        assertSame(failure, ExceptionUtils.getRootCause(error));
        verify(repository, never()).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void aReadFailureStopsTheFolderUpload() throws IOException {
        var failure = new IOException("disk error");
        when(repository.read("Project1/data.txt")).thenThrow(failure);
        var files = List.of(new ProjectFilesService.UploadedFile("data.txt", "new".getBytes(StandardCharsets.UTF_8)));

        var error = assertThrows(ConflictException.class,
                () -> service.uploadFiles(root, "", files, ConflictPolicy.OVERWRITE));

        assertEquals("openl.error.409.file.read.failed.message", error.getErrorCode());
        assertSame(failure, ExceptionUtils.getRootCause(error));
    }

    @Test
    void aFileThatCannotBeReadHasNoVersion() throws IOException {
        when(repository.read("Project1/data.txt")).thenThrow(new IOException("gone"));

        var failed = assertThrows(IllegalStateException.class, () -> service.getVersion(file));

        assertEquals("Cannot read the file 'data.txt'.", failed.getMessage());
    }

    @Test
    void aWriteBasedOnAnotherVersionIsRefusedAndWritesNothing() throws IOException {
        var written = content("edited");
        var readBefore = HashingUtils.sha256Hex(content("read before"));

        var refused = assertThrows(PreconditionFailedException.class,
                () -> service.updateResource(root, "data.txt", written, readBefore));

        assertEquals("openl.error.412.file.changed.since.read.message", refused.getErrorCode());
        verify(repository, never()).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void aWriteBasedOnTheCurrentVersionIsWritten() throws IOException {
        var current = service.getVersion(file);

        assertDoesNotThrow(() -> service.updateResource(root, "data.txt", content("edited"), current));

        verify(repository).save(any(FileData.class), any(InputStream.class));
    }

    /** Of two writes based on the same version, the one that comes second is compared with what the first wrote. */
    @Test
    void ofTwoWritesBasedOnTheSameVersionTheSecondIsRefused() throws Exception {
        var onDisk = new AtomicReference<>("on disk");
        when(repository.read("Project1/data.txt"))
                .thenAnswer(call -> new FileItem(file.getFileData(), content(onDisk.get())));
        var saving = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(repository.save(any(FileData.class), any(InputStream.class))).thenAnswer(call -> {
            saving.countDown();
            assertTrue(release.await(10, TimeUnit.SECONDS));
            onDisk.set(new String(call.<InputStream>getArgument(1).readAllBytes(), StandardCharsets.UTF_8));
            return call.getArgument(0);
        });
        var read = service.getVersion(file);
        var first = Thread.ofVirtual().start(() -> service.updateResource(root, "data.txt", content("first"), read));
        assertTrue(saving.await(10, TimeUnit.SECONDS));
        var refusal = new AtomicReference<Throwable>();
        var second = Thread.ofVirtual().start(() -> {
            try {
                service.updateResource(root, "data.txt", content("second"), read);
            } catch (RuntimeException e) {
                refusal.set(e);
            }
        });
        // The second write waits, either for the first one to end or, compared too early, in the save.
        while (second.getState() != Thread.State.WAITING && second.getState() != Thread.State.TIMED_WAITING) {
            Thread.onSpinWait();
        }

        release.countDown();
        first.join();
        second.join();

        assertInstanceOf(PreconditionFailedException.class, refusal.get());
        assertEquals("first", onDisk.get());
    }

    @Test
    void aDeletionBasedOnAnotherVersionIsRefusedAndDeletesNothing() throws IOException {
        var readBefore = HashingUtils.sha256Hex(content("read before"));

        assertThrows(PreconditionFailedException.class, () -> service.deleteResource(root, "data.txt", readBefore));

        verify(repository, never()).delete(any(FileData.class));
    }

    /** A deletion that fails before it reads the file leaves the writes based on a version that follow it free. */
    @Test
    void aDeletionFailingBeforeItReadsTheFileHoldsUpNoWriteBasedOnAVersion() throws Exception {
        when(project.isInPlace()).thenThrow(new IllegalStateException("project is gone")).thenReturn(false);
        var read = service.getVersion(file);
        assertThrows(IllegalStateException.class, () -> service.deleteResource(root, "data.txt", read));

        var later = Thread.ofVirtual().start(() -> service.updateResource(root, "data.txt", content("edited"), read));

        assertTrue(later.join(Duration.ofSeconds(10)));
        verify(repository).save(any(FileData.class), any(InputStream.class));
    }

    @Test
    void aWriteThatNamesNoVersionIsNotCompared() throws IOException {
        assertDoesNotThrow(() -> service.updateResource(root, "data.txt", content("edited")));
        assertDoesNotThrow(() -> service.deleteResource(root, "data.txt"));

        verify(repository).delete(any(FileData.class));
    }

    @Test
    void aFileAnotherProgramHoldsOpenIsToldAsLockedNamingIt() throws IOException {
        var held = new FileLockedException("data.txt", new FileSystemException("Project1/data.txt"));
        when(repository.save(any(FileData.class), any(InputStream.class))).thenThrow(held);
        when(repository.delete(any(FileData.class))).thenThrow(held);

        var edited = content("edited");
        var written = assertThrows(LockedException.class, () -> service.updateResource(root, "data.txt", edited));
        var deleted = assertThrows(LockedException.class, () -> service.deleteResource(root, "data.txt"));

        assertEquals("openl.error.423.file.locked.message", written.getErrorCode());
        assertEquals(List.of("data.txt"), List.of(written.getArgs()));
        assertEquals("openl.error.423.file.locked.message", deleted.getErrorCode());
    }

    @Test
    void anyOtherFailureOfAWriteIsAConflict() throws IOException {
        var failure = new IOException("disk full");
        when(repository.save(any(FileData.class), any(InputStream.class))).thenThrow(failure);

        var edited = content("edited");
        var refused = assertThrows(ConflictException.class, () -> service.updateResource(root, "data.txt", edited));

        assertEquals("openl.error.409.file.update.failed.message", refused.getErrorCode());
        // The failure is kept for the server log
        assertSame(failure, ExceptionUtils.getRootCause(refused));
    }

    private static InputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
