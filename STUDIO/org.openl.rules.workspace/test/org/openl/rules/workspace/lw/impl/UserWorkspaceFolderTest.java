package org.openl.rules.workspace.lw.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.impl.local.DummyLockEngine;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.file.FileSystemRepository;
import org.openl.rules.workspace.WorkspaceUserImpl;

/**
 * The folder of a user in the workspace home exists only while the user has an opened project.
 *
 * <p>A user who logs in creates nothing on the disk. Opening a project creates the folder; closing or deleting the
 * last opened project removes it again. Logging in removes the empty folders an earlier version left behind.
 *
 * @author Yury Molchan
 */
class UserWorkspaceFolderTest {

    private static final String USER = "user1";
    private static final String PROJECT = "Example 1";

    @TempDir
    Path workspaceHome;

    @TempDir
    Path designRoot;

    private LocalWorkspaceManagerImpl manager;
    private Path userFolder;
    private LocalRepository localRepository;
    private FileSystemRepository designRepository;
    private RulesProject project;

    @BeforeEach
    void init() throws Exception {
        manager = newManager();
        userFolder = workspaceHome.resolve(USER);

        // Log in: the user gets the workspace.
        localRepository = manager.getWorkspace(USER).getRepository("design");

        designRepository = new FileSystemRepository() {
            @Override
            protected String getVersion(Path file) {
                return "rev-1";
            }

            @Override
            protected String getVersion(String path) {
                return "rev-1";
            }
        };
        designRepository.setRoot(designRoot);
        designRepository.setId("design");
        designRepository.initialize();

        saveDesignProject(PROJECT);
        project = createProject(PROJECT);
    }

    @Test
    void theFolderExistsOnlyWhileAProjectIsOpened() throws Exception {
        assertFalse(Files.exists(userFolder), "Logging in must not create the folder of the user.");

        project.open();
        assertTrue(Files.isDirectory(userFolder), "Opening a project must create the folder of the user.");

        project.close();
        assertFalse(Files.exists(userFolder), "Closing the last opened project must remove the folder of the user.");

        project.open();
        assertTrue(Files.isDirectory(userFolder), "Opening the project again must create the folder anew.");

        project.delete("Deleted");
        assertFalse(Files.exists(userFolder), "Deleting the last opened project must remove the folder of the user.");
    }

    @Test
    void theFolderStaysWhileAnotherProjectIsOpened() throws Exception {
        saveDesignProject("Example 2");
        var otherProject = createProject("Example 2");
        project.open();
        otherProject.open();

        project.close();
        assertTrue(Files.isDirectory(userFolder.resolve("Example 2")), "The other project must stay opened.");

        otherProject.close();
        assertFalse(Files.exists(userFolder), "Closing the last opened project must remove the folder of the user.");
    }

    @Test
    void loggingInDeletesTheEmptyFoldersLeftBehind() throws Exception {
        createLeftovers();

        manager.refreshMetainfoRegistry(USER);

        assertFalse(Files.exists(userFolder), "Logging in must delete the empty folders left behind.");
    }

    @Test
    void theFirstLoadDeletesTheEmptyFoldersLeftBehind() throws Exception {
        createLeftovers();

        // A restart: the registry of the user is loaded anew at the first log in.
        newManager().refreshMetainfoRegistry(USER);

        assertFalse(Files.exists(userFolder), "Loading the workspace must delete the empty folders left behind.");
    }

    @Test
    void loggingInKeepsTheFolderThatHoldsSomething() throws Exception {
        createLeftovers();
        var inPlaceHistory = userFolder.resolve(FolderHelper.HISTORY_FOLDER).resolve("In Place").resolve("Main.xlsx");
        Files.createDirectories(inPlaceHistory);

        manager.refreshMetainfoRegistry(USER);

        assertTrue(Files.isDirectory(inPlaceHistory), "The edit history of a project edited in place must stay.");
        assertFalse(Files.exists(userFolder.resolve(MetainfoRegistry.METAINFO_FOLDER)));
    }

    /** The empty service folders an earlier version left behind when the last project was closed. */
    private void createLeftovers() throws IOException {
        Files.createDirectories(userFolder.resolve(MetainfoRegistry.METAINFO_FOLDER));
        Files.createDirectories(userFolder.resolve(FolderHelper.HISTORY_FOLDER));
    }

    private LocalWorkspaceManagerImpl newManager() throws IOException {
        var workspaceManager = new LocalWorkspaceManagerImpl();
        workspaceManager.setWorkspaceHome(workspaceHome.toString());
        workspaceManager.init();
        return workspaceManager;
    }

    private void saveDesignProject(String name) throws IOException {
        var fileData = new FileData();
        fileData.setName(name + "/rules/Main.xlsx");
        designRepository.save(fileData, new ByteArrayInputStream("rules".getBytes(StandardCharsets.UTF_8)));
    }

    private RulesProject createProject(String name) throws IOException {
        return new RulesProject(new WorkspaceUserImpl(USER, id -> new UserInfo(USER)),
                localRepository,
                null,
                designRepository,
                designRepository.check(name),
                new DummyLockEngine());
    }
}
