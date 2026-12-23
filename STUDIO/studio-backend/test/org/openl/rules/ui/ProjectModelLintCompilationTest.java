package org.openl.rules.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.openl.rules.ui.ProjectModelTestProjects.awaitCompiled;
import static org.openl.rules.ui.ProjectModelTestProjects.module;
import static org.openl.rules.ui.ProjectModelTestProjects.writeModule;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.openl.message.OpenLLintMessage;
import org.openl.message.OpenLMessage;
import org.openl.rules.project.instantiation.ReloadType;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolver;

class ProjectModelLintCompilationTest {

    private static final String UNUSED_AGENT_CODE =
            "Field 'agentCode' of datatype 'Policy' is not used in the current project.";

    @TempDir
    Path dir;

    private ProjectDescriptor several;
    private ProjectModel model;

    @BeforeEach
    void writeProjects() throws Exception {
        several = ProjectResolver.getInstance().resolve(writeSeveral());
        var studio = mock(WebStudio.class);
        when(studio.getProjectResolver()).thenReturn(ProjectResolver.getInstance());
        when(studio.getAllProjects()).thenReturn(List.of(several));
        model = new ProjectModel(studio);
    }

    @AfterEach
    void destroyModel() {
        model.destroy();
    }

    @Test
    void dropsTheMessagesOfAProjectOfSeveralModulesWhenItsCompilationIsStopped() throws Exception {
        model.setModuleInfo(module(several, "Rating"));
        awaitCompiled(model);
        assertEquals(List.of(UNUSED_AGENT_CODE), lintOf(model.getModuleMessages()));

        synchronized (model) {
            model.compileProject(false, false);
            assertEquals(List.of(UNUSED_AGENT_CODE), lintOf(model.getModuleMessages()));

            model.cancelCompilation();

            assertTrue(model.getCurrentCompilation().future().isCancelled());
            assertEquals(List.of(), lintOf(model.getModuleMessages()));
            assertEquals(List.of(), lintOf(model.getCompilationStatus().getAllMessage()));
        }
        awaitCompiled(model);

        assertEquals(List.of(), lintOf(model.getModuleMessages()));
    }

    @ParameterizedTest
    @EnumSource(value = ReloadType.class, names = {"SINGLE", "FORCED"})
    void dropsTheMessagesOfAProjectOfSeveralModulesUntilItCompilesAgain(ReloadType reloadType) throws Exception {
        model.setModuleInfo(module(several, "Rating"));
        awaitCompiled(model);
        assertEquals(List.of(UNUSED_AGENT_CODE), lintOf(model.getModuleMessages()));

        synchronized (model) {
            model.setModuleInfo(module(several, "Rating"), reloadType);

            assertEquals(List.of(), lintOf(model.getModuleMessages()));
        }
        awaitCompiled(model);

        assertEquals(List.of(UNUSED_AGENT_CODE), lintOf(model.getModuleMessages()));
    }

    private static List<String> lintOf(Collection<OpenLMessage> messages) {
        return messages.stream()
                .filter(OpenLLintMessage.class::isInstance)
                .map(OpenLMessage::getSummary)
                .toList();
    }

    private Path writeSeveral() throws IOException {
        var project = Files.createDirectories(dir.resolve("Several"));
        Files.writeString(project.resolve("rules.xml"), """
                <project>
                  <name>Several</name>
                  <modules>
                    <module>
                      <name>Model</name>
                      <rules-root path="Model.xls"/>
                    </module>
                    <module>
                      <name>Rating</name>
                      <rules-root path="Rating.xls"/>
                    </module>
                  </modules>
                </project>
                """);
        writeModule(project, "Model",
                new String[][]{{"Datatype Policy"}, {"String", "state"}, {"String", "agentCode"}});
        writeModule(project, "Rating",
                new String[][]{{"Environment"}, {"dependency", "Model"}},
                new String[][]{{"Method String stateOf(Policy policy)"}, {"return policy.state;"}});
        return project;
    }
}
