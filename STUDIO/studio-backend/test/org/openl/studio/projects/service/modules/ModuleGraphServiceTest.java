package org.openl.studio.projects.service.modules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.openl.rules.ui.ProjectModelTestProjects.awaitCompiled;
import static org.openl.rules.ui.ProjectModelTestProjects.module;
import static org.openl.rules.ui.ProjectModelTestProjects.writeModule;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.model.modules.ModuleGraphView;
import org.openl.studio.projects.model.modules.ModuleNodeView;
import org.openl.studio.projects.model.modules.ModuleReferenceProblem;
import org.openl.studio.projects.model.modules.ModuleReferenceView;
import org.openl.studio.projects.model.modules.ProjectLinkView;
import org.openl.studio.projects.model.modules.ProjectNodeView;
import org.openl.studio.projects.service.graph.GraphDirection;

/**
 * The project Quotes uses modules of Rates, which is not included automatically, and includes Common, which Rates uses
 * too. Portal uses Quotes.
 */
class ModuleGraphServiceTest {

    @TempDir
    private static Path dir;

    private static ProjectModel model;

    private final ModuleGraphService service = new ModuleGraphService();

    @BeforeAll
    static void compileProjects() throws Exception {
        writeProject("Common", List.of(), Map.of("Types", List.of(), "Same", List.of()));
        writeProject("Rates", List.of("Common:false", "Quotes:false"),
                Map.of("Base", List.of("Types"), "Zone", List.of("Base"), "Same", List.of(), "Idle", List.of()));
        writeProject("Quotes", List.of("Rates:false", "Common:true", "Lost:false"),
                Map.of("Main", List.of("Rates/Z*", "Helper", "Nowhere", "Same", "No*", "Helper"),
                        "Helper", List.of("Main"),
                        "Alone", List.of()));
        writeProject("Portal", List.of("Quotes:true"), Map.of("Page", List.of("Main")));
        var projects = Stream.of("Common", "Rates", "Quotes", "Portal")
                .collect(Collectors.toMap(Function.identity(), ModuleGraphServiceTest::resolve));
        var studio = mock(WebStudio.class);
        when(studio.getProjectResolver()).thenReturn(ProjectResolver.getInstance());
        when(studio.getAllProjects()).thenReturn(List.copyOf(projects.values()));
        model = new ProjectModel(studio, null);
        model.setModuleInfo(module(projects.get("Quotes"), "Main"));
        awaitCompiled(model);
    }

    @AfterAll
    static void destroyModel() {
        model.destroy();
    }

    private static ProjectDescriptor resolve(String name) {
        try {
            return ProjectResolver.getInstance().resolve(dir.resolve(name));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Writes a project.
     *
     * @param dependencies the projects it depends on, each as {@code name:autoIncluded}
     * @param modules      the names its Environment tables write, by the module
     */
    private static void writeProject(String name, List<String> dependencies, Map<String, List<String>> modules)
            throws IOException {
        var project = Files.createDirectories(dir.resolve(name));
        var declaredModules = modules.keySet()
                .stream()
                .sorted()
                .map("<module><name>%1$s</name><rules-root path=\"%1$s.xls\"/></module>"::formatted)
                .collect(Collectors.joining());
        var declaredDependencies = dependencies.stream()
                .map(dependency -> dependency.split(":"))
                .map(parts -> "<dependency><name>%s</name><autoIncluded>%s</autoIncluded></dependency>"
                        .formatted(parts[0], parts[1]))
                .collect(Collectors.joining());
        Files.writeString(project.resolve("rules.xml"),
                "<project><name>%s</name><modules>%s</modules><dependencies>%s</dependencies></project>"
                        .formatted(name, declaredModules, declaredDependencies));
        for (var module : modules.entrySet()) {
            var rows = Stream.concat(Stream.<String[]>of(new String[]{"Environment"}),
                    module.getValue().stream().map(dependency -> new String[]{"dependency", dependency}));
            var rule = new String[][]{
                    {"Method Double %s%s()".formatted(name.toLowerCase(), module.getKey())},
                    {"return 1.5;"}};
            writeModule(project, module.getKey(), rows.toArray(String[][]::new), rule);
        }
    }

    private static Set<String> modulesOf(ModuleGraphView graph) {
        return graph.projects()
                .stream()
                .flatMap(project -> project.modules().stream())
                .map(ModuleNodeView::id)
                .collect(Collectors.toSet());
    }

    private static ModuleNodeView moduleOf(ModuleGraphView graph, String id) {
        return graph.projects()
                .stream()
                .flatMap(project -> project.modules().stream())
                .filter(module -> module.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void refusesAProjectClosedMeanwhile() {
        var closed = mock(ProjectModel.class);

        var refusal = assertThrows(ConflictException.class, () -> service.buildProjectGraph(closed));
        assertEquals("openl.error.409.project.not.opened.message", refusal.getErrorCode());
    }

    /** The graph holds the project and what it depends on, and never the project that uses it. */
    @Test
    void coversWhatTheProjectIsCompiledWith() {
        var graph = service.buildProjectGraph(model);

        assertEquals(List.of("Quotes", "Rates", "Common"),
                graph.projects().stream().map(ProjectNodeView::name).toList());
        assertEquals(Set.of("Quotes/Main", "Quotes/Helper", "Quotes/Alone", "Rates/Zone", "Rates/Base",
                "Common/Types", "Common/Same"), modulesOf(graph), "Rates takes part with the modules used only");
    }

    @Test
    void linksTheProjectsByTheirDescriptors() {
        var projects = service.buildProjectGraph(model).projects();

        assertEquals(List.of(new ProjectLinkView("Rates", false, false),
                new ProjectLinkView("Common", true, false),
                new ProjectLinkView("Lost", false, true)), projects.getFirst().dependencies());
        assertEquals(Set.of("Quotes", "Rates"), projects.getLast().dependents());
        assertNull(projects.getFirst().projectId(), "the workspace of the test has no repository");
    }

    @Test
    void linksTheModulesAcrossProjects() {
        var graph = service.buildProjectGraph(model);

        assertEquals(Set.of("Rates/Zone", "Quotes/Helper"), moduleOf(graph, "Quotes/Main").dependencies());
        assertEquals(Set.of("Common/Types"), moduleOf(graph, "Rates/Base").dependencies());
        assertEquals(Set.of("Rates/Zone"), moduleOf(graph, "Rates/Base").dependents());
        assertEquals("Base.xls", moduleOf(graph, "Rates/Base").path());
        assertFalse(moduleOf(graph, "Quotes/Alone").notCompiled());
    }

    @Test
    void tellsWhereEachDependencyIsWritten() {
        var references = moduleOf(service.buildProjectGraph(model), "Quotes/Main").references();

        assertEquals(List.of("Rates/Z* B2", "Helper B3", "Helper B7", "Nowhere B4", "Same B5", "No* B6"),
                references.stream().map(reference -> reference.text() + " " + reference.cell()).toList());
        var first = references.getFirst();
        assertEquals(Set.of("Rates/Zone"), first.modules());
        assertNull(first.problem());
        assertEquals("Main.xls", first.file());
        assertEquals("Main", first.sheet());
        assertNotNull(first.tableId());
    }

    @Test
    void tellsWhyADependencyFindsNoModule() {
        var problems = moduleOf(service.buildProjectGraph(model), "Quotes/Main").references()
                .stream()
                .filter(reference -> reference.problem() != null)
                .collect(Collectors.toMap(ModuleReferenceView::text, ModuleReferenceView::problem));

        assertEquals(Map.of("Nowhere", ModuleReferenceProblem.NOT_FOUND,
                "Same", ModuleReferenceProblem.AMBIGUOUS,
                "No*", ModuleReferenceProblem.NOT_FOUND), problems);
    }

    @Test
    void tellsTheCircles() {
        var graph = service.buildProjectGraph(model);

        assertEquals(List.of(Set.of("Quotes/Main", "Quotes/Helper")), graph.moduleCycles());
        assertEquals(List.of(Set.of("Quotes", "Rates")), graph.projectCycles());
    }

    @Test
    void followsTheDependenciesOfAModule() {
        var direct = service.buildModuleGraph(model, "Main", GraphDirection.DEPENDENCIES, 1);
        assertEquals(Set.of("Quotes/Main", "Quotes/Helper", "Rates/Zone"), modulesOf(direct));
        assertEquals(List.of("Quotes", "Rates"), direct.projects().stream().map(ProjectNodeView::name).toList());

        var all = service.buildModuleGraph(model, "Main", GraphDirection.DEPENDENCIES, null);
        assertTrue(modulesOf(all).contains("Common/Types"));
    }

    @Test
    void followsTheDependentsOfAModuleOfAnotherProject() {
        var graph = service.buildModuleGraph(model, "Rates/Base", GraphDirection.DEPENDENTS, null);

        assertEquals(Set.of("Rates/Base", "Rates/Zone", "Quotes/Main", "Quotes/Helper"), modulesOf(graph));
    }

    /** What a project declares is told in full, a project outside the neighbourhood included. */
    @Test
    void tellsEveryProjectADescriptorNamesAroundAModule() {
        var around = service.buildModuleGraph(model, "Main", GraphDirection.DEPENDENCIES, 1).projects();

        assertEquals(List.of("Quotes", "Rates"), around.stream().map(ProjectNodeView::name).toList());
        assertEquals(service.buildProjectGraph(model).projects().getFirst().dependencies(),
                around.getFirst().dependencies());
        assertEquals(List.of(new ProjectLinkView("Common", false, false), new ProjectLinkView("Quotes", false, false)),
                around.getLast().dependencies());
    }

    @Test
    void listsOnlyTheRelationsOfTheDirection() {
        var below = service.buildModuleGraph(model, "Main", GraphDirection.DEPENDENCIES, 1);
        assertEquals(Set.of("Rates/Zone", "Quotes/Helper"), moduleOf(below, "Quotes/Main").dependencies());
        assertEquals(Set.of(), moduleOf(below, "Quotes/Main").dependents(), "Helper uses it, and was not asked for");
        assertEquals(Set.of(), below.projects().getLast().dependents());

        var above = service.buildModuleGraph(model, "Main", GraphDirection.DEPENDENTS, 1);
        assertEquals(Set.of(), moduleOf(above, "Quotes/Main").dependencies());
        assertEquals(Set.of("Quotes/Helper"), moduleOf(above, "Quotes/Main").dependents());
        assertEquals(6, moduleOf(above, "Quotes/Main").references().size());

        var both = service.buildModuleGraph(model, "Main", GraphDirection.BOTH, 1);
        assertEquals(Set.of("Rates/Zone", "Quotes/Helper"), moduleOf(both, "Quotes/Main").dependencies());
        assertEquals(Set.of("Quotes/Helper"), moduleOf(both, "Quotes/Main").dependents());
    }

    @Test
    void refusesAModuleTheProjectIsNotCompiledWith() {
        assertThrows(NotFoundException.class,
                () -> service.buildModuleGraph(model, "Page", GraphDirection.BOTH, null));
    }
}
