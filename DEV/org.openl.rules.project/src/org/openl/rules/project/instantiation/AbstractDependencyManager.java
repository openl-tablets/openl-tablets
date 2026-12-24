package org.openl.rules.project.instantiation;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.OpenClassUtil;
import org.openl.classloader.OpenLClassLoader;
import org.openl.dependency.AmbiguousDependencyException;
import org.openl.dependency.CompiledDependency;
import org.openl.dependency.DependencyNotFoundException;
import org.openl.dependency.DependencyType;
import org.openl.dependency.IDependencyManager;
import org.openl.dependency.ResolvedDependency;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDependencyDescriptor;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.syntax.code.IDependency;
import org.openl.syntax.impl.IdentifierNode;

@Slf4j
public abstract class AbstractDependencyManager implements IDependencyManager {

    private static final String DEPENDENCY_NOT_FOUND = "Dependency '%s' is not found.";

    // The wildcards of a dependency name: ?, * and the spaces around a slash
    private static final int ANY_CHAR = -1;
    private static final int ANY_CHARS = -2;
    private static final int SPACES = -3;
    /** The characters a regular expression counts as spaces, those a slash of a dependency name allows. */
    private static final String SPACE_CHARS = " \t\n\u000B\f\r";



    private final AtomicReference<CopyOnWriteArraySet<IDependencyLoader>> dependencyLoaders = new AtomicReference<>();
    private final AtomicReference<@Nullable LoadersByName> loadersByName = new AtomicReference<>();
    private final LinkedHashSet<DependencyRelation> dependencyRelations = new LinkedHashSet<>();
    private final ThreadLocal<Deque<IDependencyLoader>> compilationStackThreadLocal = ThreadLocal
            .withInitial(ArrayDeque::new);
    private final Map<ProjectDescriptor, OpenLClassLoader> externalJarsClassloaders = new HashMap<>();
    /** The business properties of the projects, read once: a change of a project resets them all. */
    private final Map<ProjectDescriptor, ReadPropertyModel> propertyModels = new HashMap<>();
    private final ClassLoader rootClassLoader;
    /** Reads the provided libraries of every project, behind the root class loader; created once one has any. */
    private @Nullable OpenLClassLoader providedClassLoader;
    /** Whether the provided libraries of the projects loaded are in the provided class loader. */
    private boolean providedLibrariesRead;
    protected boolean executionMode;

    /**
     * Some additional options for compilation defined externally(e.g. external dependencies, overridden system
     * properties)
     */
    @Getter(AccessLevel.PACKAGE)
    private Map<String, Object> externalParameters;

    public static ResolvedDependency buildResolvedDependency(String projectName) {
        return buildResolvedDependency(projectName, null);
    }

    public static ResolvedDependency buildResolvedDependency(String projectName, String moduleName) {
        if (moduleName == null) {
            return new ResolvedDependency(DependencyType.PROJECT, new IdentifierNode(null, null, projectName, null));
        }
        return new ResolvedDependency(DependencyType.MODULE,
                new IdentifierNode(null, null, projectName + "/" + moduleName, null));
    }

    public static ResolvedDependency buildResolvedDependency(ProjectDescriptor project) {
        return new ResolvedDependency(DependencyType.PROJECT, new IdentifierNode(null, null, project.getName(), null));
    }

    public static ResolvedDependency buildResolvedDependency(Module module) {
        return buildResolvedDependency(module.getProject().getName(), module.getName());
    }

    private record DependencyRelation(IDependencyLoader dependency, IDependencyLoader dependOnThisDependency) {

        @Override
        public String toString() {
            return "DependencyReference [dependOnThisDependency=%s, dependency=%s]".formatted(
                    dependOnThisDependency.getDependency(),
                    dependency.getDependency());
        }
    }

    /**
     * The dependency loaders by the names a dependency may call them: that of the dependency they load and that of
     * their module, both without spaces.
     *
     * @param count   the number of the loaders. Loaders are only added, so the index is made again when there are more
     * @param loaders the loaders of each name, in the order they are kept
     */
    private record LoadersByName(int count, Map<String, List<IDependencyLoader>> loaders) {

        static LoadersByName of(Collection<IDependencyLoader> all) {
            var loaders = new HashMap<String, List<IDependencyLoader>>();
            var count = 0;
            for (var loader : all) {
                count++;
                var name = withoutSpaces(loader.getDependency().getNode().getIdentifier());
                loaders.computeIfAbsent(name, e -> new ArrayList<>(1)).add(loader);
                var module = loader.getModule();
                if (module != null) {
                    var moduleName = withoutSpaces(module.getName());
                    if (!moduleName.equals(name)) {
                        loaders.computeIfAbsent(moduleName, e -> new ArrayList<>(1)).add(loader);
                    }
                }
            }
            return new LoadersByName(count, loaders);
        }

        /**
         * The loaders a name without wildcards may stand for. The spaces around a slash count for nothing in such a
         * name and other spaces do, so each loader is still to be compared.
         */
        List<IDependencyLoader> candidates(String name) {
            return loaders.getOrDefault(withoutSpaces(name), List.of());
        }

        private static String withoutSpaces(String name) {
            var end = name.length();
            var i = 0;
            while (i < end && !Character.isWhitespace(name.charAt(i))) {
                i++;
            }
            if (i == end) {
                return name;
            }
            var kept = new StringBuilder(end).append(name, 0, i);
            for (; i < end; i++) {
                if (!Character.isWhitespace(name.charAt(i))) {
                    kept.append(name.charAt(i));
                }
            }
            return kept.toString();
        }
    }

    protected AbstractDependencyManager(ClassLoader rootClassLoader,
                                        boolean executionMode,
                                        Map<String, Object> externalParameters) {
        this.rootClassLoader = rootClassLoader;
        this.executionMode = executionMode;
        this.externalParameters = new HashMap<>();
        if (externalParameters != null) {
            this.externalParameters.putAll(externalParameters);
        }
        this.externalParameters = Collections.unmodifiableMap(this.externalParameters);
    }

    protected void addDependencyLoaders(Collection<IDependencyLoader> dependencyLoadersToAdd) {
        if (dependencyLoadersToAdd != null) {
            getDependencyLoaders(); // Init dependency loaders
            dependencyLoaders.get().addAll(dependencyLoadersToAdd);
        }
    }

    public Collection<IDependencyLoader> getDependencyLoaders() {
        var loaders = dependencyLoaders.get();
        if (loaders == null) {
            synchronized (this) {
                loaders = dependencyLoaders.get();
                if (loaders == null) {
                    loaders = new CopyOnWriteArraySet<>(initDependencyLoaders());
                    dependencyLoaders.set(loaders);
                }
            }
        }
        return Collections.unmodifiableSet(loaders);
    }

    private LoadersByName getLoadersByName() {
        var loaders = getDependencyLoaders();
        var index = loadersByName.get();
        if (index == null || index.count() != loaders.size()) {
            index = LoadersByName.of(loaders);
            loadersByName.set(index);
        }
        return index;
    }

    protected abstract Set<IDependencyLoader> initDependencyLoaders();

    private Deque<IDependencyLoader> getCompilationStack() {
        return compilationStackThreadLocal.get();
    }

    // Disable cache. if cache required it should be used in loaders.
    // Locked through a block: an override may then do its own bookkeeping outside the lock before calling this.
    @Override
    public CompiledDependency loadDependency(
            ResolvedDependency dependency) throws OpenLCompilationException {
        synchronized (this) {
            final var dependencyLoader = findDependencyLoaderByDependency(dependency);
            Deque<IDependencyLoader> compilationStack = getCompilationStack();
            try {
                if (log.isDebugEnabled()) {
                    log.debug(
                            compilationStack
                                    .contains(dependencyLoader) ? "Dependency '{}' in the compilation stack."
                                    : "Dependency '{}' is not found in the compilation stack.",
                            dependency);
                }
                var isCircularDependency = compilationStack.contains(dependencyLoader);
                if (!isCircularDependency && !compilationStack.isEmpty()) {
                    var dr = new DependencyRelation(getCompilationStack().getFirst(), dependencyLoader);
                    this.addDependencyRelation(dr);
                }

                if (isCircularDependency) {
                    throw new OpenLCompilationException(
                            "Circular dependency is detected: %s.".formatted(
                                    buildCircularDependencyDetails(dependencyLoader, compilationStack)),
                            null,
                            dependency.getNode().getSourceLocation(),
                            dependency.getNode().getModule());
                }

                CompiledDependency compiledDependency;
                try {
                    compilationStack.push(dependencyLoader);
                    log.debug("Dependency '{}' is added to the compilation stack.", dependencyLoader.getDependency());
                    compiledDependency = dependencyLoader.getCompiledDependency();
                } finally {
                    compilationStack.poll();
                    log.debug("Dependency '{}' is removed from the compilation stack.",
                            dependencyLoader.getDependency());
                }

                if (compiledDependency == null) {
                    return throwDependencyNotFoundError(dependency);
                }
                return compiledDependency;
            } finally {
                if (compilationStack.isEmpty()) {
                    compilationStackThreadLocal.remove(); // Clean thread
                }
            }
        }
    }

    public IDependencyLoader findDependencyLoader(ResolvedDependency dependency) {
        return dependency == null ? null : findLoader(dependency);
    }

    private @Nullable IDependencyLoader findLoader(ResolvedDependency dependency) {
        return getLoadersByName().candidates(dependency.getNode().getIdentifier()).stream()
                .filter(e -> dependency.equals(e.getDependency()))
                .findFirst()
                .orElse(null);
    }

    /**
     * The project and every project it depends on, directly or through other projects. The project itself is the first.
     */
    public Set<ProjectDescriptor> findVisibleProjects(ProjectDescriptor project) {
        var visible = new LinkedHashSet<ProjectDescriptor>();
        visible.add(project);
        var queue = new ArrayDeque<ProjectDescriptor>();
        queue.add(project);
        while (!queue.isEmpty()) {
            var dependencies = queue.poll().getDependencies();
            if (dependencies != null) {
                dependencies.stream()
                        .map(ProjectDependencyDescriptor::getName)
                        // A <mavenArtifact> dependency with no <name> is a plain Maven artifact (jar),
                        // resolved via the project classpath — not an OpenL project reference.
                        .filter(Objects::nonNull)
                        .map(name -> findDependencyLoader(buildResolvedDependency(name)))
                        .filter(loader -> loader != null && loader.isProjectLoader())
                        .map(IDependencyLoader::getProject)
                        .filter(visible::add)
                        .forEach(queue::add);
            }
        }
        return visible;
    }

    /**
     * Builds the test that matches dependency names against the given identifier.
     *
     * <p>With wildcard support, {@code *} matches any sequence of characters, {@code ?} matches one character, and
     * {@code /} matches a slash with any whitespace around it. All other characters match only themselves.
     *
     * <p>The time of a match grows with the length of the name for an identifier without {@code *} and {@code ?}, as
     * the name of a module is, and with the length of the identifier times the length of the name for one with them,
     * however many it holds.
     */
    static Predicate<String> dependencyPattern(String identifier, boolean withWildcardSupport) {
        if (!withWildcardSupport) {
            return identifier::equals;
        }
        // A slash gives three tokens: the spaces before it, itself and the spaces after it
        var tokens = new int[identifier.length() * 3];
        var count = 0;
        var afterSlash = false;
        for (char c : identifier.toCharArray()) {
            switch (c) {
                case '*' -> tokens[count++] = ANY_CHARS;
                case '?' -> tokens[count++] = ANY_CHAR;
                case '/' -> {
                    count = withoutTrailingSpaces(tokens, count);
                    tokens[count++] = SPACES;
                    tokens[count++] = '/';
                    tokens[count++] = SPACES;
                }
                default -> {
                    if (!afterSlash || !Character.isWhitespace(c)) {
                        tokens[count++] = c;
                    }
                }
            }
            afterSlash = c == '/' || afterSlash && Character.isWhitespace(c);
        }
        var pattern = Arrays.copyOf(tokens, count);
        var wildcards = identifier.indexOf('*') >= 0 || identifier.indexOf('?') >= 0;
        return wildcards ? name -> endsMatch(pattern, name) && matches(pattern, name)
                : name -> matchesPlain(pattern, name);
    }

    /**
     * Whether the name starts with the characters before the first special token and ends with those after the last
     * one. It tells most of the names from a pattern with wildcards, so that few of them are matched in full.
     */
    private static boolean endsMatch(int[] pattern, String name) {
        var n = name.length();
        for (var i = 0; i < pattern.length && pattern[i] >= 0; i++) {
            if (i >= n || name.charAt(i) != pattern[i]) {
                return false;
            }
        }
        for (var i = 1; i <= pattern.length && pattern[pattern.length - i] >= 0; i++) {
            if (i > n || name.charAt(n - i) != pattern[pattern.length - i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the name is the tokens, none of them a wildcard. The spaces around a slash are then the only freedom,
     * and the token after them is never a space, so that all spaces of the name are taken at once.
     */
    private static boolean matchesPlain(int[] pattern, String name) {
        var n = name.length();
        var j = 0;
        for (var token : pattern) {
            if (token == SPACES) {
                while (j < n && SPACE_CHARS.indexOf(name.charAt(j)) >= 0) {
                    j++;
                }
            } else if (j < n && name.charAt(j) == token) {
                j++;
            } else {
                return false;
            }
        }
        return j == n;
    }

    /** The count of the tokens left when the whitespace characters ending them are dropped. */
    private static int withoutTrailingSpaces(int[] tokens, int count) {
        var left = count;
        while (left > 0 && tokens[left - 1] >= 0 && Character.isWhitespace(tokens[left - 1])) {
            left--;
        }
        return left;
    }

    /** Whether the name matches the tokens, each wildcard tried at every position of the name once. */
    private static boolean matches(int[] pattern, String name) {
        var n = name.length();
        // rest[j]: whether the tokens after the current one match the name from the position j to its end
        var rest = new boolean[n + 1];
        rest[n] = true;
        for (var t = pattern.length - 1; t >= 0; t--) {
            var token = pattern[t];
            var here = new boolean[n + 1];
            for (var j = n; j >= 0; j--) {
                var more = j < n;
                var c = more ? name.charAt(j) : 0;
                here[j] = switch (token) {
                    case ANY_CHAR -> more && rest[j + 1];
                    case ANY_CHARS -> rest[j] || more && here[j + 1];
                    case SPACES -> rest[j] || more && SPACE_CHARS.indexOf(c) >= 0 && here[j + 1];
                    default -> more && c == token && rest[j + 1];
                };
            }
            rest = here;
        }
        return rest[0];
    }

    private static boolean matchesDependencyName(IDependencyLoader loader,
                                                 Predicate<String> pattern,
                                                 @Nullable IDependencyLoader currentLoader) {
        var ownProject = loader.isProjectLoader() && currentLoader != null
                && Objects.equals(loader.getProject(), currentLoader.getProject());
        return !ownProject && pattern.test(loader.getDependency().getNode().getIdentifier());
    }

    private static boolean matchesType(IDependencyLoader loader, @Nullable DependencyType type) {
        return type == null || loader.isProjectLoader() == (type == DependencyType.PROJECT);
    }

    private static boolean matchesModuleName(IDependencyLoader loader, Predicate<String> pattern) {
        return !loader.isProjectLoader() && pattern.test(loader.getModule().getName());
    }

    @Override
    public Collection<ResolvedDependency> resolveDependency(IDependency dependency,
                                                            boolean withWildcardSupport) throws AmbiguousDependencyException, DependencyNotFoundException {
        var identifier = dependency.getNode().getIdentifier();
        boolean withWildcard = withWildcardSupport && (identifier.indexOf('*') >= 0 || identifier.indexOf('?') >= 0);
        var pattern = dependencyPattern(identifier, withWildcardSupport);
        IDependencyLoader currentDependencyLoader = getCompilationStack().isEmpty() ? null
                : getCompilationStack().getFirst();
        // A name with wildcards is tried on every loader, another one on the loaders of that name
        var candidates = withWildcard ? getDependencyLoaders() : getLoadersByName().candidates(identifier);
        var visibleProjects = currentDependencyLoader == null || candidates.isEmpty() ? null
                : findVisibleProjects(currentDependencyLoader.getProject());

        var matchedLoaders = candidates.stream()
                .filter(dl -> matchesType(dl, dependency.getType()))
                .filter(dl -> !Objects.equals(currentDependencyLoader, dl))
                .filter(dl -> matchesDependencyName(dl, pattern, currentDependencyLoader)
                        || matchesModuleName(dl, pattern))
                .filter(dl -> visibleProjects == null || visibleProjects.contains(dl.getProject()))
                .collect(Collectors.toSet());

        if (matchedLoaders.stream().anyMatch(e -> !e.isProjectLoader())) {
            matchedLoaders = matchedLoaders.stream()
                    .filter(e -> !e.isProjectLoader())
                    .collect(Collectors.toSet());
        }

        var ret = matchedLoaders.stream()
                .map(e -> new ResolvedDependency(e.isProjectLoader() ? DependencyType.PROJECT : DependencyType.MODULE,
                        new IdentifierNode(dependency.getNode().getType(),
                                dependency.getNode().getLocation(),
                                e.getDependency().getNode().getIdentifier(),
                                null)))
                .collect(Collectors.toSet());

        if (!withWildcard && ret.size() != 1) {
            if (ret.isEmpty()) {
                // the module being compiled is left out of the matches, so its own name finds nothing
                var itself = currentDependencyLoader != null && !currentDependencyLoader.isProjectLoader()
                        && matchesType(currentDependencyLoader, dependency.getType())
                        && (matchesDependencyName(currentDependencyLoader, pattern, null)
                                || matchesModuleName(currentDependencyLoader, pattern));
                throw new DependencyNotFoundException(
                        (itself ? "Module '%s' depends on itself." : DEPENDENCY_NOT_FOUND)
                                .formatted(dependency.getNode().getIdentifier()),
                        null,
                        dependency.getNode().getSourceLocation(),
                        dependency.getNode().getModule());
            }
            throw new AmbiguousDependencyException(
                    "Multiple dependencies '%s' are found.".formatted(dependency.getNode().getIdentifier()),
                    null,
                    dependency.getNode().getSourceLocation(),
                    dependency.getNode().getModule());
        }
        return ret;
    }

    private IDependencyLoader findDependencyLoaderByDependency(
            ResolvedDependency dependency) throws OpenLCompilationException {
        var dependencyLoader = findLoader(dependency);
        if (dependencyLoader == null) {
            throw new OpenLCompilationException(
                    DEPENDENCY_NOT_FOUND.formatted(dependency.getNode().getIdentifier()),
                    null,
                    dependency.getNode().getSourceLocation(),
                    dependency.getNode().getModule());
        }
        return dependencyLoader;
    }

    private static String buildCircularDependencyDetails(IDependencyLoader dependencyLoader,
                                                         Deque<IDependencyLoader> compilationStack) {
        var sb = new StringBuilder();

        var p = compilationStack.stream()
                .filter(e -> !e.isProjectLoader())
                .map(IDependencyLoader::getModule)
                .collect(Collectors.groupingBy(Module::getName));

        Iterator<IDependencyLoader> itr = compilationStack.iterator();
        sb.append('\'');
        sb.insert(0,
                !dependencyLoader.isProjectLoader() && p.get(dependencyLoader.getModule().getName())
                        .size() == 1 ? dependencyLoader.getModule().getName() : dependencyLoader.getDependency());
        while (itr.hasNext()) {
            var s = itr.next();
            sb.insert(0, "' -> '");
            sb.insert(0,
                    !s.isProjectLoader() && p.get(s.getModule().getName()).size() == 1 ? s.getModule().getName()
                            : s.getDependency());
            if (Objects.equals(dependencyLoader, s)) {
                break;
            }
        }
        sb.insert(0, "'");
        return sb.toString();

    }

    private CompiledDependency throwDependencyNotFoundError(IDependency dependency) throws OpenLCompilationException {
        var node = dependency.getNode();
        throw new OpenLCompilationException(DEPENDENCY_NOT_FOUND.formatted(node.getIdentifier()),
                null,
                node.getSourceLocation(),
                node.getModule());
    }

    /**
     * Returns the class loader of the classpath of the project. The project compiles with it.
     *
     * <p>A class or a resource that the classpath of the project lacks is looked up in the classpaths of its
     * dependency projects, in the order the project declares them. {@code findResource} looks at the classpath of the
     * project only, so it tells whether the project itself has a resource.
     *
     * <p>The project keeps the same class loader until {@link #resetAll()}, or until a reset dependency has put
     * generated classes, such as datatypes, into the class loader of the project or of a project it depends on.
     */
    public synchronized URLClassLoader getExternalJarsClassLoader(ProjectDescriptor project) {
        var breadcrumbs = new HashSet<ProjectDescriptor>();
        breadcrumbs.add(project);
        return getExternalJarsClassLoaderRec(project, breadcrumbs);
    }

    /**
     * Gives the business properties of a project: its folder {@code business-properties} read over the models of
     * the projects it depends on, in the order of {@code rules.xml}, or over the built-in model when it has none.
     *
     * <p>A file with a mistake is left out and the rest of the folder is kept; see
     * {@link #getPropertyModelMistakes(ProjectDescriptor)}.
     */
    public synchronized PropertyModel getPropertyModel(ProjectDescriptor project) {
        return loadedPropertyModel(project).model();
    }

    /**
     * Gives the mistakes of the files of the business properties of a project, each with its file. The mistakes of
     * the projects it depends on are not among them: those are told by their own compilation.
     */
    public synchronized List<String> getPropertyModelMistakes(ProjectDescriptor project) {
        return loadedPropertyModel(project).mistakes();
    }

    private PropertyModelLoader.Loaded loadedPropertyModel(ProjectDescriptor project) {
        getDependencyLoaders(); // Init dependency loaders
        return getPropertyModelRec(project, new HashSet<>(Set.of(project)));
    }

    /**
     * The business properties read for a project, with the files they were read from.
     *
     * @param loaded the model and the mistakes of the files
     * @param files  the text of each file of the folder as it was read
     */
    private record ReadPropertyModel(PropertyModelLoader.Loaded loaded, Map<String, String> files) {
    }

    /** The files of the folder of the business properties of a project. */
    private static Map<String, String> filesOf(ProjectDescriptor project) {
        return project.getProjectFolder() == null ? Map.of() : BusinessProperties.read(project.getProjectFolder());
    }

    /**
     * Keeps the business properties of the projects whose folders are as they were read, so that the modules of a
     * project compiled one after another share one model.
     *
     * <p>When the folder of a project changed, every model is read again, and every module of that project, and
     * of the projects that depend on it, is compiled again: no module stays compiled with the model of before.
     */
    private void dropChangedPropertyModels() {
        var changed = propertyModels.entrySet()
            .stream()
            .filter(read -> !read.getValue().files().equals(filesOf(read.getKey())))
            .map(Map.Entry::getKey)
            .toList();
        if (changed.isEmpty()) {
            return;
        }
        propertyModels.clear();
        for (var loader : List.copyOf(getDependencyLoaders())) {
            if (changed.contains(loader.getProject())) {
                reset(loader.getDependency());
            }
        }
    }

    private PropertyModelLoader.Loaded getPropertyModelRec(ProjectDescriptor project,
                                                           Set<ProjectDescriptor> breadcrumbs) {
        var cached = propertyModels.get(project);
        if (cached != null) {
            return cached.loaded();
        }
        var lower = new ArrayList<PropertyModel>();
        if (project.getDependencies() != null) {
            var loadedProjects = loadedProjects().toList();
            for (ProjectDependencyDescriptor dependency : project.getDependencies()) {
                var dependencyProject = findProject(loadedProjects, dependency.getName());
                if (dependencyProject != null && breadcrumbs.add(dependencyProject)) {
                    lower.add(getPropertyModelRec(dependencyProject, breadcrumbs).model());
                    breadcrumbs.remove(dependencyProject);
                }
            }
        }
        if (lower.isEmpty()) {
            lower.add(PropertyModel.builtIn());
        }
        var files = filesOf(project);
        var loaded = PropertyModelLoader.loadLeniently(lower, files);
        propertyModels.put(project, new ReadPropertyModel(loaded, files));
        return loaded;
    }

    private synchronized OpenLClassLoader getExternalJarsClassLoaderRec(ProjectDescriptor project,
                                                                        Set<ProjectDescriptor> breadcrumbs) {
        getDependencyLoaders(); // Init dependency loaders
        if (externalJarsClassloaders.get(project) != null) {
            return externalJarsClassloaders.get(project);
        }
        var externalJarsClassloader = new OpenLClassLoader(classPathOf(project), parentClassLoaderOf(project));
        // What the classpath of the project lacks is looked up in the dependency projects
        if (project.getDependencies() != null) {
            var loadedProjects = loadedProjects().toList();
            for (ProjectDependencyDescriptor projectDependencyDescriptor : project.getDependencies()) {
                var dependencyProject = findProject(loadedProjects, projectDependencyDescriptor.getName());
                if (dependencyProject != null && breadcrumbs.add(dependencyProject)) {
                    externalJarsClassloader
                            .addClassLoader(getExternalJarsClassLoaderRec(dependencyProject, breadcrumbs));
                    breadcrumbs.remove(dependencyProject);
                }
            }
        }
        externalJarsClassloaders.put(project, externalJarsClassloader);
        return externalJarsClassloader;
    }

    /**
     * The class loader the class loader of a project asks first: the root one, then the provided libraries of every
     * project, which the class loader of each project shares, as the application running the projects would.
     *
     * <p>The provided libraries of every project loaded are read before the first class loader of a project is built,
     * so each one has the same parent and reads the same provided libraries, whatever the order they are built in.
     */
    private ClassLoader parentClassLoaderOf(ProjectDescriptor project) {
        var root = rootClassLoader == null ? this.getClass().getClassLoader() : rootClassLoader;
        if (!providedLibrariesRead) {
            providedLibrariesRead = true;
            loadedProjects().distinct().forEach(loaded -> addProvidedLibraries(getProvidedLibraries(loaded), root));
        }
        // A project loaded later, as a workspace grows, adds its own
        addProvidedLibraries(getProvidedLibraries(project), root);
        return providedClassLoader == null ? root : providedClassLoader;
    }

    /** The projects the dependency loaders load as a whole, one for each loader of a project. */
    protected Stream<ProjectDescriptor> loadedProjects() {
        return getDependencyLoaders().stream()
                .filter(IDependencyLoader::isProjectLoader)
                .map(IDependencyLoader::getProject);
    }

    private void addProvidedLibraries(List<URL> providedLibraries, ClassLoader root) {
        if (providedLibraries.isEmpty()) {
            return;
        }
        if (providedClassLoader == null) {
            providedClassLoader = new OpenLClassLoader(new URL[0], root);
        }
        providedLibraries.forEach(providedClassLoader::addURL);
    }

    private URL[] classPathOf(ProjectDescriptor project) {
        var libraries = getLibraries(project);
        if (libraries.isEmpty()) {
            return project.getClassPathUrls();
        }
        var urls = new ArrayList<>(Arrays.asList(project.getClassPathUrls()));
        urls.addAll(libraries);
        return urls.toArray(new URL[0]);
    }

    /**
     * Returns the libraries the project takes from outside its own files, such as those its {@code rules.xml} names by
     * Maven coordinates.
     *
     * <p>The class loader of the project reads them after its own classpath. There are none by default.
     *
     * @return the locations of the libraries
     */
    protected List<URL> getLibraries(ProjectDescriptor project) {
        return List.of();
    }

    /**
     * Returns the libraries the application running the project provides, such as the {@code provided} dependencies
     * of its {@code pom.xml}, which OpenL Rule Services ship with.
     *
     * <p>The libraries of every project are read by one class loader, after the root class loader, which the class
     * loader of each project asks first: a class the root class loader has wins, and every project reads the same
     * class of a provided library. There are none by default.
     *
     * @return the locations of the libraries
     */
    protected List<URL> getProvidedLibraries(ProjectDescriptor project) {
        return List.of();
    }

    /**
     * Returns what went wrong while the dependencies of the project declared in its {@code rules.xml} were looked
     * for, such as a library that could not be downloaded.
     *
     * <p>Every module of the project and the project itself report these messages when they compile. There are none
     * by default.
     *
     * @return the messages
     */
    public Collection<OpenLMessage> getDependencyMessages(ProjectDescriptor project) {
        return List.of();
    }

    private static @Nullable ProjectDescriptor findProject(Collection<ProjectDescriptor> projects, String name) {
        return projects.stream().filter(p -> Objects.equals(name, p.getName())).findFirst().orElse(null);
    }

    @Override
    public synchronized void resetOthers(ResolvedDependency... dependencies) {
        if (dependencies == null || dependencies.length == 0) {
            return;
        }
        var dependenciesToKeep = new HashSet<IDependencyLoader>();
        for (ResolvedDependency dependency : dependencies) {
            // A dependency this manager does not load is not among the ones it could keep.
            var dependencyLoader = dependency == null ? null : findDependencyLoader(dependency);
            if (dependencyLoader != null) {
                dependenciesToKeep.add(dependencyLoader);
            }
        }
        addUsedDependencies(dependenciesToKeep);
        for (IDependencyLoader depLoader : getDependencyLoaders()) {
            if (!dependenciesToKeep.contains(depLoader)) {
                reset(depLoader.getDependency());
            }
        }
    }

    /**
     * Adds to the given dependencies every dependency they use, directly or through other dependencies.
     */
    private void addUsedDependencies(Set<IDependencyLoader> dependencies) {
        var queue = new ArrayDeque<>(dependencies);
        while (!queue.isEmpty()) {
            var depLoader = queue.poll();
            for (DependencyRelation dependencyReference : dependencyRelations) {
                if (dependencyReference.dependency().equals(depLoader)
                        && dependencies.add(dependencyReference.dependOnThisDependency())) {
                    queue.add(dependencyReference.dependOnThisDependency());
                }
            }
        }
    }

    /**
     * Remove given dependency from cache.
     *
     * <p>A dependency this manager does not load has nothing cached and is left alone.
     *
     * @param dependency to be cleaned from cache.
     */
    protected synchronized void reset(ResolvedDependency dependency) {
        if (dependency == null) {
            return;
        }
        var dependencyLoader = findDependencyLoader(dependency);
        if (dependencyLoader == null) {
            // A dependency this manager does not load has nothing compiled here to drop: asked for later, it
            // is compiled from its sources as they stand then.
            return;
        }
        var projectClassloaderToReset = new HashSet<ProjectDescriptor>();
        var dependenciesToReset = collectDependenciesToReset(dependencyLoader, projectClassloaderToReset);
        var dependenciesReferencesToRemove = dependencyRelations.stream()
                .filter(dependencyReference -> dependenciesToReset.contains(dependencyReference.dependency()))
                .toList();
        for (IDependencyLoader dependencyToReset : dependenciesToReset) {
            if (dependencyToReset.getRefToCompiledDependency() != null) {
                log.debug("Dependency '{}' is reset.", dependencyToReset.getDependency());
            }
            dependencyToReset.reset();
        }
        dependenciesReferencesToRemove.forEach(dependencyRelations::remove);
        dropChangedPropertyModels();
        for (ProjectDescriptor projectDescriptor : projectClassloaderToReset) {
            var cl = externalJarsClassloaders.get(projectDescriptor);
            if (cl != null) {
                releaseClassLoader(cl);
            }
            externalJarsClassloaders.remove(projectDescriptor);
            projectDescriptor.releaseClassPath();
        }
        // A class loader that is kept finds a Groovy source written since the last compilation
        externalJarsClassloaders.values().forEach(OpenLClassLoader::forgetAbsentSources);
    }

    /**
     * Collects the dependency and every dependency using it, directly or through other dependencies.
     *
     * <p>Datatypes are generated into the project classloader. When a collected dependency contains datatypes, the
     * whole project of the given dependency needs to be recompiled. That project and every project depending on it
     * are added to the given projects to reset, and every dependency loaded from them is collected too.
     */
    private Set<IDependencyLoader> collectDependenciesToReset(IDependencyLoader dependencyLoader,
                                                              Set<ProjectDescriptor> projectsToReset) {
        var queue = new ArrayDeque<IDependencyLoader>();
        queue.add(dependencyLoader);
        var dependenciesToReset = new HashSet<IDependencyLoader>();
        dependenciesToReset.add(dependencyLoader);
        while (!queue.isEmpty()) {
            var depLoader = queue.poll();
            for (DependencyRelation dependencyReference : dependencyRelations) {
                if (dependencyReference.dependOnThisDependency().equals(depLoader)
                        && dependenciesToReset.add(dependencyReference.dependency())) {
                    queue.add(dependencyReference.dependency());
                }
            }
            if (isAppliedChangesToClasspath(depLoader)) {
                addProjectToReset(dependencyLoader.getProject(), projectsToReset, dependenciesToReset, queue);
            }
        }
        return dependenciesToReset;
    }

    private static boolean isAppliedChangesToClasspath(IDependencyLoader dependencyLoader) {
        var compiledDependency = dependencyLoader.getRefToCompiledDependency();
        return compiledDependency != null
                && compiledDependency.getCompiledOpenClass().getOpenClassWithErrors() instanceof XlsModuleOpenClass openClass
                && openClass.isAppliedChangesToClasspath();
    }

    /**
     * Adds the project and every project depending on it to the projects to reset. Each dependency loaded from
     * them, which is not reset yet, is added to the dependencies to reset and to the queue.
     */
    private void addProjectToReset(ProjectDescriptor project,
                                   Set<ProjectDescriptor> projectsToReset,
                                   Set<IDependencyLoader> dependenciesToReset,
                                   Queue<IDependencyLoader> queue) {
        var projects = new ArrayDeque<ProjectDescriptor>();
        projects.add(project);
        while (!projects.isEmpty()) {
            var pd = projects.poll();
            if (projectsToReset.add(pd)) {
                for (IDependencyLoader dl : getDependencyLoaders()) {
                    if (Objects.equals(dl.getProject(), pd) && dependenciesToReset.add(dl)) {
                        queue.add(dl);
                    }
                    if (dependsOnProject(dl, pd)) {
                        projects.add(dl.getProject());
                    }
                }
            }
        }
    }

    private static boolean dependsOnProject(IDependencyLoader dependencyLoader, ProjectDescriptor project) {
        if (!dependencyLoader.isProjectLoader()) {
            return false;
        }
        var dependencies = dependencyLoader.getProject().getDependencies();
        return dependencies != null && dependencies.stream()
                .anyMatch(dependency -> Objects.equals(dependency.getName(), project.getName()));
    }

    @Override
    public synchronized void resetAll() {
        for (var entry : externalJarsClassloaders.entrySet()) {
            releaseClassLoader(entry.getValue());
            entry.getKey().releaseClassPath();
        }
        externalJarsClassloaders.clear();
        propertyModels.clear();
        if (providedClassLoader != null) {
            releaseClassLoader(providedClassLoader);
            providedClassLoader = null;
        }
        providedLibrariesRead = false;
        getDependencyLoaders().forEach(IDependencyLoader::reset);
        dependencyRelations.clear();
    }

    /** Lets go of a class loader this manager built, once nothing is compiled with it any more. */
    protected void releaseClassLoader(ClassLoader classLoader) {
        OpenClassUtil.releaseClassLoader(classLoader);
    }

    private synchronized void addDependencyRelation(DependencyRelation dependencyRelation) {
        dependencyRelations.add(dependencyRelation);
    }

}
