package org.openl.studio.projects.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.RepositoryProjects;
import org.openl.studio.projects.service.ProjectFolders.Use;

class ProjectFoldersTest {

    private static final String REPO = "design";

    @ParameterizedTest
    @CsvSource({
            "rules/Auto, HELD",
            "/rules/Auto/, HELD",
            "rules, HELD",
            "rules/Auto/Nested, FREE",
            "rules/Aut, FREE",
            "rules/Auto-2, FREE",
            "rules/AutoX, FREE",
            "other, FREE"})
    void tellsWhetherAProjectLivesInAFolderOfACompleteRepository(String folder, Use use) {
        var folders = new ProjectFolders(REPO, held("rules/Auto", "rules/Home/Policy"), true);

        assertEquals(use, folders.useOf(folder));
    }

    @Test
    void cannotTellAFreeFolderWhileTheRepositoryIsNotReadWhole() {
        var folders = new ProjectFolders(REPO, held("rules/Auto"), false);

        assertEquals(Use.HELD, folders.useOf("rules/Auto"), "a known project holds its folder");
        assertEquals(Use.HELD, folders.useOf("rules"));
        assertEquals(Use.UNKNOWN, folders.useOf("rules/Home"));
    }

    @Test
    void readsTheFoldersOfTheProjectsOfEveryBranch() {
        var projects = List.of(project("rules/Auto"), project("rules/Home/Policy"));
        var repository = mock(DesignTimeRepository.class);
        when(repository.getProjectsInAllBranches(REPO)).thenReturn(new RepositoryProjects(projects, true));

        var folders = ProjectFolders.of(repository, REPO);

        assertEquals(REPO, folders.repositoryId());
        assertEquals(held("rules/Auto", "rules/Home/Policy"), folders.held());
        assertTrue(folders.complete());
        assertEquals(Use.HELD, folders.useOf("rules/Home"));
    }

    @Test
    void knowsNothingOfAnUnknownRepository() {
        var repository = mock(DesignTimeRepository.class);
        when(repository.getProjectsInAllBranches(REPO)).thenReturn(RepositoryProjects.UNKNOWN);

        var folders = ProjectFolders.of(repository, REPO);

        assertFalse(folders.complete());
        assertEquals(Use.UNKNOWN, folders.useOf("rules/Auto"));
    }

    private static TreeSet<String> held(String... folders) {
        var held = new TreeSet<String>();
        for (var folder : folders) {
            held.add(REPO + ":/" + folder);
        }
        return held;
    }

    private static AProject project(String folder) {
        var project = mock(AProject.class);
        var repository = mock(Repository.class);
        var data = new FileData();
        data.setName(folder);
        when(project.getRepository()).thenReturn(repository);
        when(project.getFileData()).thenReturn(data);
        return project;
    }
}
