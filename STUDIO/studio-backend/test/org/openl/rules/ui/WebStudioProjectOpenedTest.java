package org.openl.rules.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;

/**
 * Which project the model holds: a project of the same name in another folder is another one to compile.
 *
 * @author Yury Molchan
 */
class WebStudioProjectOpenedTest {

    private static final ProjectId RATING = ProjectIds.of("design", "Rating");
    private static final ProjectId POLICY = ProjectIds.of("design", "Policy");

    @Test
    void holdsTheProjectOfTheNameInTheSameFolder() {
        var studio = studioHolding(project("Domain", "maven/domain-1.0.0-SNAPSHOT-100"));

        assertTrue(studio.isProjectOpened(project("Domain", "maven/domain-1.0.0-SNAPSHOT-100")));
    }

    @Test
    void aNewDownloadOfTheProjectIsAnotherProject() {
        var studio = studioHolding(project("Domain", "maven/domain-1.0.0-SNAPSHOT-100"));

        assertFalse(studio.isProjectOpened(project("Domain", "maven/domain-1.0.0-SNAPSHOT-200")),
                "a new snapshot is unpacked into a folder of its own");
    }

    @Test
    void holdsNoProjectOfAnotherNameOrNoneAtAll() {
        var studio = studioHolding(project("Domain", "maven/domain-1.0.0-100"));

        assertFalse(studio.isProjectOpened(project("Other", "maven/domain-1.0.0-100")));
        assertFalse(studio.isProjectOpened(null));
        assertFalse(WebStudioMocks.studio(mock(ProjectModel.class)).isProjectOpened(project("Domain", "x")));
    }

    @Test
    void holdsTheCurrentProjectOnItsOwnBranchOnly() {
        var studio = studioHolding(project("Rating", "rating"));
        assertFalse(studio.holdsProject(RATING, "main"), "no project is current");

        makeCurrent(studio, project("Rating", "rating"), RATING);

        assertTrue(studio.holdsProject(RATING, "main"));
        assertFalse(studio.holdsProject(RATING, "release"));
        assertFalse(studio.holdsProject(POLICY, "main"));
    }

    @Test
    void aProjectBeingOpenedIsNotHeldUntilTheModelLetsGoOfThePreviousOne() {
        var studio = studioHolding(project("Rating", "rating"));
        makeCurrent(studio, project("Policy", "policy"), POLICY);

        assertFalse(studio.holdsProject(POLICY, "main"));
        assertFalse(studio.holdsProject(RATING, "main"));
    }

    /** The model holds the new project already, while the answer is about the previous one. */
    @Test
    void holdsNoProjectThatIsReplacedWhileItIsAskedAbout() {
        var policy = project("Policy", "policy");
        var studio = studioHolding(policy);
        makeCurrent(studio, project("Rating", "rating"), RATING);
        var rating = studio.getCurrentProject();
        doAnswer(call -> {
            ReflectionTestUtils.setField(studio, "currentProject", policy);
            return rating;
        }).when(studio).getCurrentProject();

        assertFalse(studio.holdsProject(RATING, "main"));
    }

    private static void makeCurrent(WebStudio studio, ProjectDescriptor descriptor, ProjectId id) {
        var current = mock(RulesProject.class);
        when(current.getProjectId()).thenReturn(id);
        when(current.getBranch()).thenReturn("main");
        ReflectionTestUtils.setField(studio, "currentProject", descriptor);
        doReturn(current).when(studio).getCurrentProject();
    }

    private static WebStudio studioHolding(ProjectDescriptor project) {
        var module = new Module();
        module.setProject(project);
        var model = mock(ProjectModel.class);
        when(model.getModuleInfo()).thenReturn(module);
        return WebStudioMocks.studio(model);
    }

    private static ProjectDescriptor project(String name, String folder) {
        var project = new ProjectDescriptor();
        project.setName(name);
        project.setProjectFolder(Path.of(folder));
        return project;
    }
}
