package org.openl.studio.projects.service.modules;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import org.openl.dependency.DependencyReference;
import org.openl.dependency.ResolvedDependency;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.instantiation.AbstractDependencyManager;
import org.openl.rules.project.instantiation.IDependencyLoader;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDependencyDescriptor;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.validation.ValidationUtils;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.model.modules.ModuleGraphView;
import org.openl.studio.projects.model.modules.ModuleNodeView;
import org.openl.studio.projects.model.modules.ModuleReferenceProblem;
import org.openl.studio.projects.model.modules.ModuleReferenceView;
import org.openl.studio.projects.model.modules.ProjectLinkView;
import org.openl.studio.projects.model.modules.ProjectNodeView;
import org.openl.studio.projects.service.graph.GraphDirection;
import org.openl.studio.projects.service.graph.GraphLinks;
import org.openl.studio.projects.service.tables.TableModules;

/**
 * Builds the dependency graph of the modules of a compiled project, and of the projects these belong to.
 *
 * <p>The graph covers what the project is compiled with: its own modules, and those of the projects it depends on,
 * directly or through another one. A project that uses the compiled one takes no part in its compilation, so it is
 * not in the graph.
 *
 * <p>What a module depends on is what its compilation found, so nothing is known of a module that is not compiled.
 *
 * @author Vladyslav Pikus
 */
@Service
public class ModuleGraphService {

    /**
     * Builds the graph of everything the project is compiled with.
     *
     * @param model compiled project model
     */
    public ModuleGraphView buildProjectGraph(ProjectModel model) {
        var compilation = Compilation.of(model);
        return compilation.view(compilation.modules().keySet(), compilation.projects().keySet(), GraphDirection.BOTH);
    }

    /**
     * Builds the graph around one module.
     *
     * <p>A module and a project list only the relations of the direction asked for. The projects that a project
     * declares in its {@code rules.xml} are always listed, in full.
     *
     * @param model      compiled project model
     * @param moduleName name of a module of the project, or {@code Project/Module} for one of a project it depends on
     * @param direction  which dependencies to follow
     * @param maxDepth   how many dependencies away from the module to go, or {@code null} for no limit
     * @throws NotFoundException when the project is compiled with no such module
     */
    public ModuleGraphView buildModuleGraph(ProjectModel model,
                                            String moduleName,
                                            GraphDirection direction,
                                            @Nullable Integer maxDepth) {
        var compilation = Compilation.of(model);
        var root = compilation.idOf(moduleName);
        var moduleIds = compilation.moduleLinks().reachable(root, direction, maxDepth);
        return compilation.view(moduleIds, compilation.projectNamesOf(moduleIds), direction);
    }

    /** A module of the compilation, and what it was compiled into: nothing while it is not compiled. */
    private record CompiledModule(String id, Module module, @Nullable XlsModuleOpenClass compiled) {

        static CompiledModule of(IDependencyLoader loader) {
            var dependency = loader.getRefToCompiledDependency();
            return new CompiledModule(ModuleGraphService.idOf(loader.getDependency()),
                    loader.getModule(),
                    dependency == null ? null : ValidationUtils.moduleOf(dependency.getCompiledOpenClass()));
        }

        List<DependencyReference> references() {
            return compiled == null ? List.of() : compiled.getDependencyReferences();
        }

        Set<String> dependencies() {
            return references().stream()
                    .flatMap(reference -> reference.modules().stream())
                    .map(ModuleGraphService::idOf)
                    .collect(Collectors.toSet());
        }
    }

    /**
     * What a project is compiled with.
     *
     * @param projects  the projects by name, the compiled one first, then those it reaches by its dependencies
     * @param modules   the modules by id
     * @param locations where the files of the modules are
     * @param ids       the identifier a project is opened by
     */
    private record Compilation(Map<String, ProjectDescriptor> projects,
                               Map<String, CompiledModule> modules,
                               TableModules locations,
                               Function<ProjectDescriptor, @Nullable String> ids,
                               GraphLinks projectLinks,
                               GraphLinks moduleLinks) {

        static Compilation of(ProjectModel model) {
            var opened = model.getModuleInfo();
            var manager = model.getWebStudioWorkspaceDependencyManager();
            // Another request may close the project while this one waits for its compilation
            if (opened == null || manager == null) {
                throw new ConflictException("project.not.opened.message");
            }
            var project = opened.getProject();
            var projects = manager.findVisibleProjects(project)
                    .stream()
                    .collect(Collectors.toMap(ProjectDescriptor::getName, Function.identity(), (one, other) -> one,
                            LinkedHashMap::new));
            var modules = manager.findLoadersCompiledWith(project)
                    .stream()
                    .filter(loader -> !loader.isProjectLoader())
                    .map(CompiledModule::of)
                    .collect(Collectors.toMap(CompiledModule::id, Function.identity(), (one, other) -> one,
                            LinkedHashMap::new));
            return new Compilation(projects,
                    modules,
                    TableModules.ofWorkspace(model),
                    TableModules.projectIds(model),
                    GraphLinks.of(projects, Compilation::namesOfDependencies),
                    GraphLinks.of(modules, CompiledModule::dependencies));
        }

        /** The projects a project declares a dependency on. A library names no project, so it is none of them. */
        private static List<ProjectDependencyDescriptor> dependenciesOf(ProjectDescriptor project) {
            return Stream.ofNullable(project.getDependencies())
                    .flatMap(Collection::stream)
                    .filter(dependency -> dependency.getName() != null)
                    .toList();
        }

        private static List<String> namesOfDependencies(ProjectDescriptor project) {
            return dependenciesOf(project).stream().map(ProjectDependencyDescriptor::getName).toList();
        }

        /** The id of the module a request names: by its name in the compiled project, or by its id. */
        String idOf(String moduleName) {
            var own = projects.keySet().iterator().next();
            var ownId = AbstractDependencyManager.buildResolvedDependency(own, moduleName).getNode().getIdentifier();
            return Stream.of(ownId, moduleName)
                    .filter(modules::containsKey)
                    .findFirst()
                    .orElseThrow(() -> new NotFoundException("project.module.identifier.message"));
        }

        /** Names of the projects the modules belong to. */
        Set<String> projectNamesOf(Set<String> moduleIds) {
            return moduleIds.stream()
                    .map(id -> modules.get(id).module().getProject().getName())
                    .collect(Collectors.toSet());
        }

        /**
         * The graph of the modules and the projects asked for.
         *
         * @param moduleIds    ids of the modules the graph holds
         * @param projectNames names of the projects the graph holds, those of the modules among them
         * @param direction    which relations the modules and the projects list
         */
        ModuleGraphView view(Set<String> moduleIds, Set<String> projectNames, GraphDirection direction) {
            var nodes = projects.values()
                    .stream()
                    .filter(project -> projectNames.contains(project.getName()))
                    .map(project -> projectNode(project, projectNames, moduleIds, direction))
                    .toList();
            return new ModuleGraphView(nodes,
                    projectLinks.cyclesThrough(projectNames),
                    moduleLinks.cyclesThrough(moduleIds));
        }

        private Stream<CompiledModule> modulesOf(String projectName, Set<String> moduleIds) {
            return modules.values()
                    .stream()
                    .filter(module -> moduleIds.contains(module.id()))
                    .filter(module -> projectName.equals(module.module().getProject().getName()));
        }

        private ProjectNodeView projectNode(ProjectDescriptor project,
                                            Set<String> projectNames,
                                            Set<String> moduleIds,
                                            GraphDirection direction) {
            var name = project.getName();
            var links = dependenciesOf(project).stream()
                    .map(dependency -> new ProjectLinkView(dependency.getName(),
                            dependency.isAutoIncluded(),
                            !projects.containsKey(dependency.getName())))
                    .toList();
            return new ProjectNodeView(name,
                    ids.apply(project),
                    links,
                    direction.includesDependents() ? projectLinks.dependentsOf(name, projectNames) : Set.of(),
                    modulesOf(name, moduleIds).map(module -> moduleNode(module, moduleIds, direction)).toList());
        }

        private ModuleNodeView moduleNode(CompiledModule module, Set<String> moduleIds, GraphDirection direction) {
            return new ModuleNodeView(module.id(),
                    module.module().getName(),
                    module.module().getRulesRootPath(),
                    direction.includesDependencies() ? moduleLinks.dependenciesOf(module.id(), moduleIds) : Set.of(),
                    direction.includesDependents() ? moduleLinks.dependentsOf(module.id(), moduleIds) : Set.of(),
                    module.references().stream().map(this::referenceView).toList(),
                    module.compiled() == null);
        }

        private ModuleReferenceView referenceView(DependencyReference reference) {
            var node = reference.node();
            var uri = node.getModule().getUri();
            var place = new XlsUrlParser(uri);
            var found = reference.modules()
                    .stream()
                    .map(ModuleGraphService::idOf)
                    .collect(Collectors.toCollection(TreeSet::new));
            return ModuleReferenceView.builder()
                    .text(node.getIdentifier())
                    .modules(found)
                    .problem(problemOf(reference))
                    .file(Optional.ofNullable(locations.fileOf(uri)).orElseGet(place::getWbName))
                    .sheet(place.getWsName())
                    .cell(place.getCell())
                    .tableId(node.getParent() instanceof TableSyntaxNode table ? table.getId() : null)
                    .build();
        }

        private static @Nullable ModuleReferenceProblem problemOf(DependencyReference reference) {
            if (reference.ambiguous()) {
                return ModuleReferenceProblem.AMBIGUOUS;
            }
            return reference.modules().isEmpty() ? ModuleReferenceProblem.NOT_FOUND : null;
        }
    }

    /** The id of a module, {@code Project/Module}, as the compilation names it. */
    private static String idOf(ResolvedDependency dependency) {
        return dependency.getNode().getIdentifier();
    }
}
