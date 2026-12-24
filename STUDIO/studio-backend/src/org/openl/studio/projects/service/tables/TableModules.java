package org.openl.studio.projects.service.tables;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.instantiation.IDependencyLoader;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.util.StringTool;

/**
 * Says which module of a project a table belongs to.
 *
 * <p>A table is addressed by the location the engine knows it at, and every module covers the workbook it is
 * written in. A screen that sends a reader to a table needs the module as much as the table itself: the editor
 * opens a module, and a table is read through the one that holds it.
 *
 * @author Vladyslav Pikus
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class TableModules {

    /**
     * Where a table lives: the module holding it, and the project that module belongs to.
     *
     * <p>The project is answered only where the modules were addressed — a screen that has to send a reader to
     * a table needs it, because a table exercised by this project may be written in one it depends on.
     *
     * <p>A project downloaded from the Maven repository is addressed by the id it is opened under in the session:
     * {@code maven:groupId:artifactId:version}.
     *
     * @param module      name of the module holding the table
     * @param projectId   identifier the Projects API addresses that project by, absent when it has none, such as a
     *                    dependency of no repository of the workspace that no Maven coordinates tell
     * @param projectName name of that project, absent when the project is not addressed
     */
    public record TableLocation(String module, @Nullable String projectId, @Nullable String projectName) {

        /**
         * The same location, as told to a reader of the given project.
         *
         * <p>The project is named only when it is another one, such as a project the given one depends on. A table
         * of the given project is told by its module alone: the reader knows which project it asked about.
         *
         * @param projectName name of the project the reader asked about, or {@code null} when it is not known
         * @return this location, or one naming no project when the table belongs to the given project
         */
        public TableLocation seenFrom(@Nullable String projectName) {
            return projectName != null && projectName.equals(this.projectName)
                    ? new TableLocation(module, null, null)
                    : this;
        }
    }

    /**
     * A module, the location its workbook sits at, its path in the project, and the project it belongs to.
     *
     * <p>Working the location out reads the file system, and a table read asks about every cell of a table, so
     * it is worked out once here rather than on each question.
     */
    private record ModuleLocation(String name, String uri, String path, @Nullable ProjectAddress project) {

        /**
         * Whether a file is the workbook of the module, or a Markdown file under the folder of a module written as one:
         * a workbook in that folder is a module of its own.
         */
        boolean holds(String file) {
            return Module.ownsTable(uri, file);
        }

        TableLocation asTableLocation() {
            return project == null ? new TableLocation(name, null, null)
                    : new TableLocation(name, project.id(), project.name());
        }
    }

    /**
     * How the Projects API addresses a project, and what it is called.
     *
     * @param id   identifier the Projects API opens the project by, absent when it cannot open it
     * @param name name of the project, which tells it apart from the project a reader asked about
     */
    private record ProjectAddress(@Nullable String id, String name) {
    }

    private final List<ModuleLocation> modules;

    /** Where a table the compiler built, and no workbook holds, is read: the module it is reached from. */
    private final Function<String, @Nullable TableLocation> generated;

    /** The id of the table at a location, as the compilation the modules were located through names it. */
    private final Function<String, @Nullable String> ids;

    /** Locates the modules that have a workbook to hold tables and a name to be opened by. */
    private static TableModules locate(Stream<Module> modules) {
        return new TableModules(locations(modules, module -> null), tableUri -> null, tableUri -> null);
    }

    private static List<ModuleLocation> locations(Stream<Module> modules,
                                                  Function<Module, ProjectAddress> addressing) {
        return modules
                .filter(module -> module.getName() != null && module.getRulesRootPath() != null)
                .map(module -> new ModuleLocation(module.getName(), module.getRelativeUri(),
                        module.getRulesRootPath(), addressing.apply(module)))
                .toList();
    }

    /**
     * The modules of a project, ready to be asked about a table.
     *
     * @param descriptor project descriptor, or {@code null} when the project has none resolved
     * @return the modules to ask, answering nothing for a project without a descriptor
     */
    public static TableModules of(@Nullable ProjectDescriptor descriptor) {
        return descriptor == null ? none() : locate(descriptor.getModules().stream());
    }

    /** No modules to ask: a table read outside a project, which has no module to be opened through. */
    public static TableModules none() {
        return new TableModules(List.of(), tableUri -> null, tableUri -> null);
    }

    /**
     * The given modules, ready to be asked about a table.
     *
     * @param modules modules of a project, or of everything the workspace has compiled
     * @return the modules to ask
     */
    public static TableModules of(Collection<Module> modules) {
        return locate(modules.stream());
    }

    /**
     * The modules of everything the workspace has compiled: the project being read and the projects it depends
     * on.
     *
     * <p>A table of a dependency belongs to that project's module, and a screen sending a reader to it has to
     * name that module rather than one of this project's.
     *
     * @param model the compiled project
     * @return the modules to ask, answering nothing for a project that has not been compiled
     */
    public static TableModules ofWorkspace(ProjectModel model) {
        return located(model, module -> null);
    }

    /**
     * The modules of everything the workspace has compiled, each addressed by the project it belongs to.
     *
     * <p>A screen that sends a reader to a table has to name both: the module reads the table, and the project
     * is the one the module belongs to, which for a table of a dependency is not the project being read.
     *
     * @param model the compiled project
     * @return the modules to ask, answering nothing for a project that has not been compiled
     */
    public static TableModules ofWorkspaceAddressed(ProjectModel model) {
        var studio = model.getStudio();
        if (studio == null) {
            return ofWorkspace(model);
        }
        var addresses = addressing(studio);
        return located(model, module -> module.getProject() == null ? null : addresses.apply(module.getProject()));
    }

    /**
     * The identifier the Projects API opens a project by, for the projects the workspace has compiled.
     *
     * @param model the compiled project
     * @return tells the identifier of a project, {@code null} for one the API cannot open
     */
    public static Function<ProjectDescriptor, @Nullable String> projectIds(ProjectModel model) {
        return addressing(model.getStudio()).andThen(ProjectAddress::id);
    }

    /** The modules the workspace has compiled, addressed as the caller asked for. */
    private static TableModules located(ProjectModel model, Function<Module, ProjectAddress> addressing) {
        var dependencyManager = model.getWebStudioWorkspaceDependencyManager();
        if (dependencyManager == null) {
            return none();
        }
        var opened = Optional.ofNullable(model.getModuleInfo())
                .flatMap(module -> locations(Stream.of(module), addressing).stream().findFirst())
                .map(ModuleLocation::asTableLocation);
        return new TableModules(locations(dependencyManager.getDependencyLoaders()
                .stream()
                .filter(loader -> !loader.isProjectLoader())
                .map(IDependencyLoader::getModule)
                .filter(Objects::nonNull), addressing),
                opened.map(location -> generatedIn(model, location)).orElse(tableUri -> null),
                idsIn(model));
    }

    /**
     * The ids of the tables the workspace has compiled, by the location the engine knows each table at.
     *
     * <p>The tables are indexed by their locations once, on the first question: a table read cell by cell, and the
     * data model of a graph, ask about many. A location no table has exactly is looked for as
     * {@link ProjectModel#getNode} looks for it, once.
     */
    private static Function<String, @Nullable String> idsIn(ProjectModel model) {
        var index = new AtomicReference<Map<String, TableSyntaxNode>>();
        var answered = new ConcurrentHashMap<String, Optional<String>>();
        return tableUri -> answered.computeIfAbsent(tableUri, uri -> {
            var located = index.updateAndGet(tables -> tables != null ? tables : byLocation(model)).get(uri);
            return Optional.ofNullable(located != null ? located : model.getNode(uri)).map(TableSyntaxNode::getId);
        }).orElse(null);
    }

    /** The tables the workspace has compiled by their locations, the tables of the module open first. */
    private static Map<String, TableSyntaxNode> byLocation(ProjectModel model) {
        var tables = new HashMap<String, TableSyntaxNode>();
        Stream.concat(Arrays.stream(model.getTableSyntaxNodes()), model.getAllTableSyntaxNodes().stream())
                .forEach(table -> tables.putIfAbsent(table.getUri(), table));
        return tables;
    }

    /**
     * The module open, for a table the compiler built for it.
     *
     * <p>Only a location in a workbook the engine built itself is looked for among those tables, each once: a table
     * read cell by cell asks again and again about the same ones. The compiler builds such a table when a word
     * leading to it is read, which is before its location is asked about.
     */
    private static Function<String, @Nullable TableLocation> generatedIn(ProjectModel model, TableLocation opened) {
        var answered = new ConcurrentHashMap<String, Boolean>();
        return tableUri -> ProjectModel.inCompilersWorkbook(tableUri)
                && Boolean.TRUE.equals(answered.computeIfAbsent(tableUri, model::holdsTable)) ? opened : null;
    }

    /**
     * How a project is addressed, resolved once per project.
     *
     * <p>A project is looked up by the repository it sits in, which the studio knows by the project's name.
     */
    private static Function<ProjectDescriptor, ProjectAddress> addressing(WebStudio studio) {
        var repositoryOfProject = new HashMap<String, String>();
        studio.getProjects()
                .forEach((repositoryId, descriptors) -> descriptors
                        .forEach(descriptor -> repositoryOfProject.putIfAbsent(descriptor.getName(), repositoryId)));
        var addressOfProject = new HashMap<String, ProjectAddress>();
        return descriptor -> addressOfProject.computeIfAbsent(descriptor.getName(),
                name -> address(studio, repositoryOfProject.get(name), descriptor));
    }

    private static ProjectAddress address(WebStudio studio,
                                          @Nullable String repositoryId,
                                          ProjectDescriptor descriptor) {
        if (descriptor.getProjectFolder() == null) {
            return new ProjectAddress(null, descriptor.getName());
        }
        var project = repositoryId == null ? null : studio.projectOf(repositoryId, descriptor);
        if (project != null) {
            return new ProjectAddress(project.getProjectId().value(), descriptor.getName());
        }
        // A project of no repository of the workspace, or another folder than the one of the project of its name
        var resolver = studio.getMavenDependencyResolver();
        var coordinates = resolver == null ? null : resolver.coordinatesOf(descriptor.getProjectFolder());
        // Named without an id when nothing tells it, so its tables are not taken for those of the project asked about
        return new ProjectAddress(coordinates == null ? null : coordinates.projectId(), descriptor.getName());
    }

    /**
     * The same modules, without the compilation they were located through.
     *
     * <p>What is kept for later reads stays as it is now, whatever the session compiles after. A table the compiler
     * built is located nowhere, and no id of a table is told.
     *
     * @return the modules, each still addressed by its project
     */
    public TableModules detached() {
        return new TableModules(modules, tableUri -> null, tableUri -> null);
    }

    /**
     * The module holding the table at the given location.
     *
     * @param tableUri location the engine knows the table at
     * @return name of the module, or {@code null} for a table none of these modules holds
     */
    public @Nullable String moduleOf(@Nullable String tableUri) {
        var location = locationOf(tableUri);
        return location == null ? null : location.module();
    }

    /**
     * The id of the compiled table at the given location.
     *
     * @param tableUri location the engine knows the table at
     * @return the id of the table, or {@code null} for a location no compiled table stands at
     */
    public @Nullable String tableIdOf(String tableUri) {
        return ids.apply(tableUri);
    }

    /**
     * The path in its project of the file at the given location: a workbook of one of these modules, or a file of
     * a module written as a folder.
     *
     * @param location location the engine knows a place of the file at, such as a line of it
     * @return path of the file, or {@code null} for a file none of these modules holds
     */
    public @Nullable String fileOf(String location) {
        var uri = XlsUrlParser.fileUriOf(location);
        return modules.stream()
                .filter(module -> module.holds(uri))
                .findFirst()
                .map(module -> inFolder(module.path(), StringTool.decodeURL(uri.substring(module.uri().length()))))
                .orElse(null);
    }

    private static String inFolder(String folder, String path) {
        return path.isEmpty() || folder.endsWith("/") ? folder + path : folder + "/" + path;
    }

    /**
     * Where the table at the given location lives: the module holding it, and the project of that module.
     *
     * <p>A table the compiler built to choose between the versions of an overloaded rule is written in no
     * workbook. It lives in the module open, which it is reached from, as long as the modules were located through
     * that module's compilation.
     *
     * @param tableUri location the engine knows the table at
     * @return where it lives, or {@code null} for a table none of these modules holds
     */
    public @Nullable TableLocation locationOf(@Nullable String tableUri) {
        if (tableUri == null) {
            return null;
        }
        var file = XlsUrlParser.fileUriOf(tableUri);
        return modules.stream()
                .filter(module -> module.holds(file))
                .findFirst()
                .map(ModuleLocation::asTableLocation)
                .orElseGet(() -> generated.apply(tableUri));
    }
}
