package org.openl.rules.webstudio.dependencies;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.Locked;
import lombok.extern.slf4j.Slf4j;
import org.apache.maven.model.building.ModelBuildingException;
import org.apache.maven.model.building.ModelProblem;
import org.eclipse.aether.AbstractRepositoryListener;
import org.eclipse.aether.ConfigurationProperties;
import org.eclipse.aether.DefaultRepositorySystemSession;
import org.eclipse.aether.RepositoryEvent;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.collection.DependencyCollectionContext;
import org.eclipse.aether.collection.DependencySelector;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.graph.DependencyFilter;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.repository.RepositoryPolicy;
import org.eclipse.aether.resolution.ArtifactDescriptorException;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.resolution.ArtifactResult;
import org.eclipse.aether.resolution.DependencyRequest;
import org.eclipse.aether.resolution.DependencyResolutionException;
import org.eclipse.aether.resolution.DependencyResult;
import org.eclipse.aether.resolution.VersionRangeResolutionException;
import org.eclipse.aether.spi.connector.filter.RemoteRepositoryFilterSource;
import org.eclipse.aether.spi.connector.transport.TransporterFactory;
import org.eclipse.aether.supplier.RepositorySystemSupplier;
import org.eclipse.aether.supplier.SessionBuilderSupplier;
import org.eclipse.aether.transport.file.FileTransporterFactory;
import org.eclipse.aether.transport.jdk.JdkTransporterFactory;
import org.eclipse.aether.util.artifact.ArtifactIdUtils;
import org.eclipse.aether.util.artifact.JavaScopes;
import org.eclipse.aether.util.filter.DependencyFilterUtils;
import org.eclipse.aether.util.filter.ScopeDependencyFilter;
import org.eclipse.aether.util.graph.selector.AndDependencySelector;
import org.eclipse.aether.util.graph.visitor.PreorderDependencyNodeConsumerVisitor;
import org.eclipse.aether.util.repository.AuthenticationBuilder;
import org.eclipse.aether.util.repository.SimpleResolutionErrorPolicy;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.project.model.ProjectDependencyDescriptor;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.project.resolving.ProjectResolvingException;
import org.openl.studio.dependencies.service.MavenCoordinates;
import org.openl.util.FileUtils;
import org.openl.util.StringUtils;
import org.openl.util.ZipUtils;

/**
 * Downloads from a Maven repository the dependencies a {@code rules.xml} names by Maven coordinates.
 *
 * <p>A dependency with no {@code <name>} is a library: it is downloaded with the libraries it needs at runtime, and
 * OpenL Studio puts them on the classpath of the project. The dependencies a {@code pom.xml} of the project declares
 * are libraries too, as the OpenL Maven Plugin packs them into the {@code lib} folder of the project; the
 * {@code pom.xml} decides of a library both name. Its {@code provided} dependencies are downloaded too, unless OpenL
 * Studio ships them itself: the application running the project provides them. A dependency with a {@code <name>} is
 * an OpenL project, named by its coordinates or by the {@code zip} of the {@code pom.xml} whose project has the name:
 * its archive is downloaded and unpacked, and OpenL Studio compiles it as a dependency when the workspace has no
 * project of that name.
 *
 * <p>The coordinates are written as {@code groupId:artifactId[:extension[:classifier]]:version}, as the OpenL Maven
 * Plugin reads them, so a coordinate without the extension names a {@code zip} archive.
 *
 * <p>Nothing is downloaded while no repository is set. What was found, or failed, is kept in memory for a few
 * minutes, so a project that compiles again does not ask the repository each time. The files are kept in a local
 * repository between restarts.
 *
 * @author Yury Molchan
 */
@Component
@Slf4j
public class MavenDependencyResolver implements DisposableBean {

    /** How long what was found, or failed, is kept in memory. */
    static final Duration CACHE_PERIOD = Duration.ofMinutes(5);

    /** The extension of the archive of an OpenL project. */
    public static final String ZIP = "zip";
    private static final String REPOSITORY_ID = "openl";
    static final String POM = "pom";
    /**
     * A part of coordinates: no path separator and no dot first, so it names no file outside the local repository,
     * and a group, mapped to folders, starts in none above it.
     */
    private static final Pattern COORDINATE_PART = Pattern.compile("[\\w+-][\\w.+-]*");
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    private static final int REQUEST_TIMEOUT_MILLIS = 60_000;
    /**
     * The filter that asks the repository only for the groups its {@code .meta/prefixes.txt} lists. A repository
     * manager grouping a proxy of Maven Central with hosted repositories may publish the list of the proxy alone, so
     * the filter would refuse every artifact of the company; Maven 3 does not use it either.
     */
    private static final String PREFIXES_FILTER = "aether.remoteRepositoryFilter.prefixes";
    private static final DependencyFilter NOT_TEST = new ScopeDependencyFilter(JavaScopes.TEST, JavaScopes.SYSTEM);
    /**
     * Accepts the libraries of a project and what they need at runtime.
     *
     * <p>Rejects the archive of another OpenL project and a library of the groups that OpenL brings itself. Also
     * rejects what these need.
     */
    private static final DependencyFilter LIBRARIES = DependencyFilterUtils.andFilter(NOT_TEST,
            wholePath(EffectivePom::isLibrary),
            // The dependency management can give the provided scope to a library that another library needs
            (node, parents) -> !isProvided(node) || wholePath(MissingLibraries::isMissing).accept(node, parents));
    /**
     * Accepts the libraries that a deployment includes. A library that the dependency management makes provided is not
     * such a library.
     */
    private static final DependencyFilter DEPLOYED_LIBRARIES = DependencyFilterUtils.andFilter(LIBRARIES,
            (node, parents) -> !isProvided(node));
    /** The archives of OpenL projects, and those they depend on in turn. */
    private static final DependencyFilter PROJECTS = DependencyFilterUtils.andFilter(
            DependencyFilterUtils.classpathFilter(JavaScopes.RUNTIME),
            wholePath(EffectivePom::isProject));

    private final @Nullable RemoteRepository repository;
    private final Path localRepository;
    private final Clock clock;
    private final Map<Object, Cached<?>> cache = new ConcurrentHashMap<>();
    private final Object extractLock = new Object();
    /** Resolutions read the local repository together; a removal from it runs alone. */
    private final ReadWriteLock repositoryLock = new ReentrantReadWriteLock();
    private final LocalMavenRepository local;
    private final MissingArtifacts missing;
    /** The files read by what keeps them in use a while, released once it is gone. */
    private final Map<Object, Set<Path>> held = new WeakHashMap<>();
    /** Created at the first resolution, as no resolution may happen at all. */
    private final AtomicReference<@Nullable RepositorySystem> system = new AtomicReference<>();
    private final Object systemLock = new Object();

    @Autowired
    public MavenDependencyResolver(@Value("${maven.repository.url:}") @Nullable String url,
                                   @Value("${maven.repository.username:}") @Nullable String username,
                                   @Value("${maven.repository.password:}") @Nullable String password,
                                   @Value("${maven.repository.local}") String localRepository) {
        this(url, username, password, Path.of(localRepository), Clock.systemUTC());
    }

    MavenDependencyResolver(@Nullable String url,
                            @Nullable String username,
                            @Nullable String password,
                            Path localRepository,
                            Clock clock) {
        this.repository = remoteRepository(url, username, password);
        // Maven Resolver tells the files it reads by absolute paths, so the folder is told so too
        this.localRepository = localRepository.toAbsolutePath().normalize();
        this.clock = clock;
        this.local = new LocalMavenRepository(this.localRepository, clock);
        this.missing = new MissingArtifacts(clock, CACHE_PERIOD);
    }

    private static @Nullable RemoteRepository remoteRepository(@Nullable String url,
                                                               @Nullable String username,
                                                               @Nullable String password) {
        if (StringUtils.isBlank(url)) {
            return null;
        }
        var builder = new RemoteRepository.Builder(REPOSITORY_ID, "default", url.trim())
                .setSnapshotPolicy(new RepositoryPolicy(true,
                        RepositoryPolicy.UPDATE_POLICY_ALWAYS,
                        RepositoryPolicy.CHECKSUM_POLICY_WARN));
        if (StringUtils.isNotBlank(username)) {
            builder.setAuthentication(new AuthenticationBuilder().addUsername(username)
                    .addPassword(password)
                    .build());
        }
        return builder.build();
    }

    /** Whether a Maven repository is set to download the dependencies from. */
    public boolean isEnabled() {
        return repository != null;
    }

    /**
     * Downloads the libraries the project names by Maven coordinates and those its {@code pom.xml} declares, with the
     * libraries they need at runtime.
     *
     * @param pom     the {@code pom.xml} of the project, or {@code null} when it has none or carries its
     *                libraries, as a project downloaded from the Maven repository does in its {@code lib} folder
     * @return the libraries found, and what went wrong; nothing while no repository is set
     */
    public Libraries librariesOf(ProjectDescriptor project, @Nullable ProjectPom pom) {
        return librariesNamed(libraryCoordinatesOf(project.getDependencies()), pom);
    }

    /**
     * Downloads the libraries that the coordinates name and the libraries that the {@code pom.xml} declares. Also
     * downloads the libraries that they need at runtime.
     *
     * <p>Reads the {@code pom.xml} as Maven does, with its parents, its properties and its dependency management. The
     * dependency management also sets the version of the coordinates.
     *
     * <p>The archive of another OpenL project is not a library, because that project compiles with its own libraries.
     * The groups that OpenL brings itself are not libraries: {@code org.openl.rules}, {@code org.openl} and
     * {@code org.slf4j}. What these artifacts need is also left out. The OpenL Maven Plugin does not put them into the
     * {@code lib} folder either.
     *
     * <p>The {@code provided} dependencies of the {@code pom.xml}, and what they need, are a separate list. The
     * application that runs the project ships them. OpenL Studio does not download a library that it ships. It
     * downloads a module of OpenL that only OpenL Rule Services ship. Thus the scripts of the project can use its
     * classes.
     *
     * @param coordinates the coordinates of the libraries, as the dependencies without a name write them
     * @param pom         the {@code pom.xml} of the project, or {@code null} when it has none
     * @return the libraries found and the messages. The result is empty if no repository is set
     */
    Libraries librariesNamed(List<String> coordinates, @Nullable ProjectPom pom) {
        return libraries(coordinates, pom, true);
    }

    /**
     * Downloads the libraries a deployment of the project carries: those of
     * {@link #librariesNamed(List, ProjectPom)}, but the {@code provided} ones, which the application running the
     * project ships. A {@code provided} library the Maven repository lacks does not stop the deployment.
     *
     * @param coordinates the coordinates of the libraries, as the dependencies without a name write them
     * @param pom         the {@code pom.xml} of the project, or {@code null} when it has none
     * @return the libraries found, and what went wrong; nothing while no repository is set
     */
    public Libraries librariesToDeploy(List<String> coordinates, @Nullable ProjectPom pom) {
        return libraries(coordinates, pom, false);
    }

    private Libraries libraries(List<String> coordinates, @Nullable ProjectPom pom, boolean withProvided) {
        var distinct = coordinates.stream().map(String::trim).distinct().toList();
        if (!isEnabled() || distinct.isEmpty() && pom == null) {
            return Libraries.NONE;
        }
        var key = new LibrariesKey(distinct, pom, withProvided);
        return cached(key, () -> resolveLibraries(key));
    }

    /**
     * Whether the folder holds a project downloaded from the Maven repository: one in the local repository, which
     * carries its libraries and names the projects it depends on in its {@code rules.xml}.
     */
    public boolean isDownloaded(Path folder) {
        return folder.toAbsolutePath().normalize().startsWith(localRepository);
    }
    /**
     * Downloads the OpenL project the dependency names by Maven coordinates.
     *
     * @param dependency a dependency with a name and Maven coordinates
     * @return the project, or what went wrong; nothing while no repository is set
     */
    public DownloadedProject projectOf(ProjectDependencyDescriptor dependency) {
        var coordinates = dependency.getMavenArtifact();
        if (!isEnabled() || coordinates == null || dependency.getName() == null) {
            return DownloadedProject.NONE;
        }
        return cached(new ProjectKey(dependency.getName(), coordinates),
                () -> resolveProject(dependency.getName(), coordinates));
    }

    /**
     * Downloads the OpenL project the Maven coordinates name, whatever its name: a project looked at by its
     * coordinates, which no dependency may name.
     *
     * @param coordinates the coordinates of the archive of the project, as a dependency writes them
     * @return the project, or what went wrong; nothing while no repository is set
     */
    public DownloadedProject projectAt(String coordinates) {
        if (!isEnabled()) {
            return DownloadedProject.NONE;
        }
        return cached(new ProjectKey(null, coordinates), () -> resolveProject(null, coordinates));
    }

    /**
     * The OpenL projects the {@code pom.xml} of a project depends on, as the OpenL Maven Plugin finds them: the
     * archives of its {@code zip} dependencies and those they depend on in turn, by the names their {@code rules.xml}
     * give. A dependency of the {@code rules.xml} of the project that names only a project is the project of that
     * name.
     *
     * <p>A pom-less project gives the projects its {@code rules.xml} names by Maven coordinates too, when the
     * dependency management of its anchor sets another version of them, as the plugin builds it with that version.
     *
     * <p>A project downloaded from the Maven repository has none to tell: the archive of the project that depends on
     * it named those it depends on in turn.
     *
     * @param pom the {@code pom.xml}, or {@code null} when the project has none
     * @return the coordinates of the projects by their names, and what went wrong; nothing while no repository is set
     */
    public PomProjects projectsOfPom(@Nullable ProjectPom pom) {
        if (!isEnabled() || pom == null) {
            return PomProjects.NONE;
        }
        return cached(new PomProjectsKey(pom), () -> resolvePomProjects(pom));
    }

    /**
     * The coordinates of the libraries among the dependencies: a dependency without a name is a library.
     *
     * @param dependencies the dependencies a {@code rules.xml} declares, or {@code null} when it declares none
     * @return the coordinates, in the order the dependencies declare them
     */
    public static List<String> libraryCoordinatesOf(@Nullable Collection<ProjectDependencyDescriptor> dependencies) {
        if (dependencies == null) {
            return List.of();
        }
        return dependencies.stream()
                .filter(dependency -> dependency.getName() == null)
                .map(ProjectDependencyDescriptor::getMavenArtifact)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * The dependencies that name an OpenL project by Maven coordinates, those of the project of its name a
     * {@code pom.xml} depends on winning over those the dependency names.
     *
     * @param dependencies the dependencies a {@code rules.xml} declares, or {@code null} when it declares none
     * @param pomProjects  the coordinates of the projects the {@code pom.xml} depends on, by name
     * @return the dependencies, in the order they are declared
     * @see #projectsOfPom(ProjectPom)
     */
    public static List<ProjectDependencyDescriptor> namedMavenDependenciesOf(
            @Nullable Collection<ProjectDependencyDescriptor> dependencies,
            Map<String, String> pomProjects) {
        if (dependencies == null) {
            return List.of();
        }
        return dependencies.stream()
                .filter(dependency -> dependency.getName() != null)
                .map(dependency -> withPomCoordinates(dependency, pomProjects))
                .filter(dependency -> dependency.getMavenArtifact() != null)
                .toList();
    }

    /**
     * The dependency with the coordinates of the project of its name a {@code pom.xml} depends on, which win over
     * those it names itself, as the {@code pom.xml} decides in the OpenL Maven Plugin.
     *
     * @param dependency  a dependency with a name
     * @param pomProjects the coordinates of the projects the {@code pom.xml} depends on, by name
     * @return the dependency, or a copy of it with the coordinates of the {@code pom.xml}
     */
    public static ProjectDependencyDescriptor withPomCoordinates(ProjectDependencyDescriptor dependency,
                                                                 Map<String, String> pomProjects) {
        var coordinates = pomProjects.get(dependency.getName());
        if (coordinates == null || coordinates.equals(dependency.getMavenArtifact())) {
            return dependency;
        }
        var named = new ProjectDependencyDescriptor();
        named.setName(dependency.getName());
        named.setMavenArtifact(coordinates);
        return named;
    }

    /**
     * Answers what is kept for the key, or resolves it again once the period has passed. A resolution runs once for
     * every caller asking for the same key meanwhile. What no project has asked for during the period, such as the
     * coordinates a {@code rules.xml} no longer names, is forgotten.
     */
    @SuppressWarnings("unchecked")
    <T> T cached(Object key, Supplier<T> resolution) {
        var now = clock.instant();
        cache.values().removeIf(cached -> cached.isExpired(now));
        var fresh = new Cached<T>(new CompletableFuture<>(), now.plus(CACHE_PERIOD));
        var current = (Cached<T>) cache.compute(key,
                (k, cached) -> cached == null || cached.isExpired(now) ? fresh : cached);
        if (current == fresh) {
            try {
                fresh.answer().complete(resolution.get());
            } catch (RuntimeException | Error e) {
                // Every caller waiting for the answer is told the failure, and the next one resolves again
                cache.remove(key, fresh);
                fresh.answer().completeExceptionally(e);
                throw e;
            }
        }
        return current.answer().join();
    }

    /** The size of the files kept in the local repository, in bytes. */
    long localRepositorySize() {
        return local.size();
    }

    /**
     * Removes from the local repository the versions no project needs: those unused for longer than the period, then,
     * while the versions downloaded or used are larger than the limit, those used longest ago. What the answers kept in
     * memory name stays, since the projects compiled at the moment read it.
     *
     * @param unusedFor how long a version may stay unused, or {@code null} for no limit
     * @param maxBytes  how large the versions downloaded or used may grow, or {@code 0} for no limit
     * @return what was removed
     */
    @Locked.Write("repositoryLock")
    LocalMavenRepository.Removal cleanLocalRepository(@Nullable Duration unusedFor, long maxBytes) {
        return local.clean(unusedFor, maxBytes, filesInUse());
    }

    /**
     * Removes every file of the local repository and forgets every answer, so each project downloads its
     * dependencies again when it compiles next. A file the operating system keeps open, as Windows does for a jar a
     * class loader reads, stays.
     *
     * @return what was removed
     */
    @Locked.Write("repositoryLock")
    LocalMavenRepository.Removal clearLocalRepository() {
        cache.clear();
        missing.clear();
        return local.clear();
    }

    /**
     * Keeps the files from a cleanup of the local repository while the holder is in use: a dependency manager
     * reading the libraries and the downloaded projects it compiles, or a session reading the downloaded projects it
     * opened. They are released once nothing refers to the holder.
     *
     * @param holder what reads the files
     * @param files  the files, or the folders of the unpacked projects
     */
    public void hold(Object holder, Collection<Path> files) {
        if (!files.isEmpty()) {
            synchronized (held) {
                held.computeIfAbsent(holder, key -> new HashSet<>()).addAll(files);
            }
        }
    }

    /**
     * The files in use: those the answers kept in memory name, the libraries and the unpacked projects, and those
     * the dependency managers and the sessions hold.
     */
    private List<Path> filesInUse() {
        var files = new ArrayList<Path>();
        synchronized (held) {
            held.values().forEach(files::addAll);
        }
        for (Cached<?> cached : cache.values()) {
            switch (cached.answer().getNow(null)) {
                case Libraries libraries -> {
                    files.addAll(libraries.files());
                    files.addAll(libraries.provided());
                }
                case DownloadedProject downloaded when downloaded.project() != null ->
                        files.add(downloaded.project().getProjectFolder());
                case null, default -> {
                    // Nothing found, so nothing read
                }
            }
        }
        return files;
    }

    /** How many answers are kept in memory. */
    int cachedAnswers() {
        return cache.size();
    }

    /**
     * Resolves the libraries of the project and, separately, the {@code provided} libraries.
     *
     * <p>What a {@code provided} library needs stays with that library, also when a library of the project needs it.
     * The project reads its own libraries first.
     *
     * <p>If the download of a {@code provided} module of OpenL fails, the project gets a warning and the other
     * downloads continue. The scripts of the project may not use that module.
     */
    @Locked.Read("repositoryLock")
    private Libraries resolveLibraries(LibrariesKey key) {
        var messages = new ArrayList<OpenLMessage>();
        try (var session = newSession()) {
            var pom = key.pom() == null ? null : effectivePom(key.pom(), session, repositories(), messages);
            var managed = pom == null ? List.<Dependency>of() : pom.managed();
            var declared = pom == null || !key.withProvided() ? List.<Dependency>of() : pom.provided();
            var libraries = request(librariesOf(key.coordinates(), pom, messages),
                    managed,
                    key.withProvided() ? LIBRARIES : DEPLOYED_LIBRARIES);
            var files = filesOf(session, libraries, messages);
            var providedSession = new DefaultRepositorySystemSession(session);
            providedSession.setDependencySelector(
                    AndDependencySelector.newInstance(session.getDependencySelector(), new MissingLibraries()));
            var providedFiles = filesOf(providedSession, request(declared, managed, NOT_TEST), messages);
            return new Libraries(files, providedFiles, messages);
        }
    }

    /**
     * The libraries that the {@code pom.xml} declares, and the libraries that the coordinates name.
     *
     * <p>Coordinates that are not valid add a message.
     */
    private static List<Dependency> librariesOf(List<String> coordinates,
                                                @Nullable EffectivePom pom,
                                                List<OpenLMessage> messages) {
        var libraries = new ArrayList<>(pom == null ? List.<Dependency>of() : pom.libraries());
        for (String coordinate : coordinates) {
            var artifact = artifactOf(coordinate);
            if (artifact == null) {
                messages.add(error("The Maven coordinates '%s' are not valid.".formatted(coordinate)));
            } else if (pom == null) {
                libraries.add(new Dependency(artifact, JavaScopes.RUNTIME));
            } else if (!pom.declares(artifact)) {
                libraries.add(new Dependency(pom.managedVersionOf(artifact), JavaScopes.RUNTIME));
            }
        }
        return libraries;
    }

    private DependencyRequest request(List<Dependency> dependencies,
                                      List<Dependency> managed,
                                      DependencyFilter filter) {
        return new DependencyRequest(new CollectRequest(dependencies, managed, repositories()), filter);
    }

    /** The files of the libraries that the request names, and of the libraries that they need. */
    private List<Path> filesOf(RepositorySystemSession session,
                               DependencyRequest request,
                               List<OpenLMessage> messages) {
        if (request.getCollectRequest().getDependencies().isEmpty()) {
            return List.of();
        }
        return resolve(session, request, messages)
                .stream()
                .filter(ArtifactResult::isResolved)
                .map(ArtifactResult::getArtifact)
                .filter(MavenDependencyResolver::isClasspathFile)
                .map(Artifact::getPath)
                .toList();
    }

    /** Accepts a node if the node and all its parents pass. The root of the graph has no artifact and always passes. */
    private static DependencyFilter wholePath(Predicate<Artifact> accepted) {
        return (node, parents) -> Stream.concat(Stream.of(node), parents.stream())
                .map(DependencyNode::getArtifact)
                .allMatch(artifact -> artifact == null || accepted.test(artifact));
    }

    private static boolean isProvided(DependencyNode node) {
        return node.getDependency() != null && JavaScopes.PROVIDED.equals(node.getDependency().getScope());
    }

    /** The repository the dependencies are downloaded from, as a resolution asks for it. */
    private List<RemoteRepository> repositories() {
        return List.of(Objects.requireNonNull(repository));
    }

    /** Whether the file goes on the classpath: a POM only names what a dependency of the type {@code pom} brings. */
    private static boolean isClasspathFile(Artifact artifact) {
        return !POM.equals(artifact.getExtension());
    }

    /** Reads the {@code pom.xml} as Maven does, or tells why it cannot be read. */
    private @Nullable EffectivePom effectivePom(ProjectPom pom,
                                                RepositorySystemSession session,
                                                List<RemoteRepository> repositories,
                                                List<OpenLMessage> messages) {
        try {
            return EffectivePom.read(pom,
                    new PomModelResolver(system(), session, repositories),
                    session.getArtifactTypeRegistry());
        } catch (ModelBuildingException e) {
            log.warn("Cannot read the pom.xml of a project.", e);
            messages.add(error("Cannot read the pom.xml of the project: " + e.getProblems()
                    .stream()
                    .filter(problem -> problem.getSeverity() != ModelProblem.Severity.WARNING)
                    .map(ModelProblem::getMessage)
                    .collect(Collectors.joining(" "))));
            return null;
        }
    }

    /** Downloads what the request names. A failed download adds a message, and the other downloads continue. */
    private List<ArtifactResult> resolve(RepositorySystemSession session,
                                         DependencyRequest request,
                                         List<OpenLMessage> messages) {
        try {
            return system().resolveDependencies(session, request).getArtifactResults();
        } catch (DependencyResolutionException e) {
            log.warn("Cannot download the Maven dependencies {}.", request.getCollectRequest().getDependencies(), e);
            messages.addAll(problemsOf(e.getResult()));
            return e.getResult().getArtifactResults();
        }
    }

    /**
     * The messages about the files and the POMs that OpenL Studio cannot download or read.
     *
     * <p>If both the file and the POM of an artifact fail, only the file gives a message.
     */
    private static List<OpenLMessage> problemsOf(DependencyResult result) {
        var ofModules = neededByModulesOnly(result.getRoot());
        var problems = new ArrayList<OpenLMessage>();
        var failed = new HashSet<String>();
        for (ArtifactResult file : result.getArtifactResults()) {
            if (!file.isResolved()) {
                var artifact = file.getRequest().getArtifact();
                failed.add(ArtifactIdUtils.toVersionlessId(artifact));
                file.getExceptions().forEach(e -> problems.add(downloadProblem(e, severityOf(artifact, ofModules))));
            }
        }
        for (Exception e : result.getCollectExceptions()) {
            var artifact = failedArtifact(e);
            if (artifact == null || !failed.contains(ArtifactIdUtils.toVersionlessId(artifact))) {
                problems.add(downloadProblem(e, severityOf(artifact, ofModules)));
            }
        }
        return problems;
    }

    /** The artifact whose POM or versions the exception is about, or {@code null} for another exception. */
    private static @Nullable Artifact failedArtifact(Exception e) {
        return switch (e) {
            case ArtifactDescriptorException descriptor -> descriptor.getResult().getRequest().getArtifact();
            case VersionRangeResolutionException range -> range.getResult().getRequest().getArtifact();
            default -> null;
        };
    }

    /**
     * The severity of a failed download.
     *
     * <p>A module of OpenL, and what only such modules need, gives a warning. The scripts of the project may not use
     * these modules.
     */
    private static Severity severityOf(@Nullable Artifact artifact, Set<String> ofModules) {
        return artifact != null
                && (EffectivePom.isEmbedded(artifact) || ofModules.contains(ArtifactIdUtils.toVersionlessId(artifact)))
                ? Severity.WARN
                : Severity.ERROR;
    }

    /** The artifacts that the modules of OpenL need, but no other dependency of the project needs. */
    private static Set<String> neededByModulesOnly(DependencyNode root) {
        var ofModules = new HashSet<String>();
        var ofOthers = new HashSet<String>();
        for (DependencyNode dependency : root.getChildren()) {
            var needed = EffectivePom.isEmbedded(dependency.getArtifact()) ? ofModules : ofOthers;
            dependency.accept(new PreorderDependencyNodeConsumerVisitor(
                    node -> needed.add(ArtifactIdUtils.toVersionlessId(node.getArtifact()))));
        }
        ofModules.removeAll(ofOthers);
        return ofModules;
    }

    private PomProjects resolvePomProjects(ProjectPom pom) {
        var messages = new ArrayList<OpenLMessage>();
        var byName = new LinkedHashMap<String, String>();
        // Read outside the lock: the project of an archive may be resolved by a thread that waits for the lock
        for (ArtifactResult result : downloadPomProjects(pom, byName, messages)) {
            if (result.isResolved()) {
                var coordinates = coordinatesOf(result.getArtifact());
                var project = projectAt(coordinates).project();
                // An archive that is no OpenL project is no project the rules.xml can name
                if (project != null && project.getName() != null) {
                    byName.putIfAbsent(project.getName(), coordinates);
                }
            }
        }
        return new PomProjects(byName, messages);
    }

    /**
     * Downloads the archives of the OpenL projects the {@code pom.xml} depends on.
     *
     * @param byName   takes the projects the dependency management of the anchor of a pom-less project sets
     * @param messages takes what went wrong
     * @return the archives asked for, downloaded or not
     */
    @Locked.Read("repositoryLock")
    private List<ArtifactResult> downloadPomProjects(ProjectPom pom,
                                                     Map<String, String> byName,
                                                     List<OpenLMessage> messages) {
        try (var session = newSession()) {
            var model = effectivePom(pom, session, repositories(), messages);
            if (model == null) {
                return List.of();
            }
            byName.putAll(managedProjects(pom, model));
            if (model.projects().isEmpty()) {
                return List.of();
            }
            // A module of the same build is built with it, not downloaded
            var root = PomReactor.rootOf(pom);
            var modules = root == null
                    ? Set.<String>of()
                    : cached(new ReactorKey(root.text(), root.path()), () -> PomReactor.modulesOf(root));
            var projects = model.projects()
                    .stream()
                    .filter(dependency -> !PomReactor.holds(modules, dependency.getArtifact()))
                    .toList();
            if (projects.isEmpty()) {
                return List.of();
            }
            return resolve(session, request(projects, model.managed(), PROJECTS), messages);
        }
    }

    /**
     * The coordinates of the OpenL projects the {@code rules.xml} of a pom-less project names, by their names, whose
     * versions the dependency management of its anchor sets, as the OpenL Maven Plugin sets them. A project the
     * management leaves alone keeps the coordinates of its dependency.
     */
    private static Map<String, String> managedProjects(ProjectPom pom, EffectivePom model) {
        var managed = new LinkedHashMap<String, String>();
        pom.projects().forEach((name, coordinates) -> {
            var artifact = artifactOf(coordinates);
            var version = artifact == null ? null : model.managedVersionOf(artifact).getVersion();
            if (version != null && !version.equals(artifact.getVersion())) {
                managed.put(name, coordinatesOf(artifact.setVersion(version)));
            }
        });
        return managed;
    }

    /**
     * The coordinates of the archive as {@code rules.xml} writes them: a plain {@code zip}, the packaging of an OpenL
     * project, without its extension, as a project is addressed by; another one with its extension and classifier.
     */
    private static String coordinatesOf(Artifact artifact) {
        return ZIP.equals(artifact.getExtension()) && artifact.getClassifier().isEmpty()
                ? "%s:%s:%s".formatted(artifact.getGroupId(), artifact.getArtifactId(), artifact.getBaseVersion())
                : ArtifactIdUtils.toBaseId(artifact);
    }

    /**
     * Downloads and reads the project. A project of a dependency must have the name of the dependency; a project
     * downloaded with no name to have may have any.
     */
    @Locked.Read("repositoryLock")
    private DownloadedProject resolveProject(@Nullable String name, String coordinates) {
        var ofDependency = name == null ? "" : " of the dependency '%s'".formatted(name);
        var artifact = artifactOf(coordinates);
        if (artifact == null) {
            return new DownloadedProject(null,
                    error("The Maven coordinates '%s'%s are not valid.".formatted(coordinates, ofDependency)));
        }
        Path archive;
        try (var session = newSession()) {
            var request = new ArtifactRequest(artifact, repositories(), null);
            archive = system().resolveArtifact(session, request).getArtifact().getPath();
        } catch (ArtifactResolutionException e) {
            log.warn("Cannot download the project{} from '{}'.", ofDependency, coordinates, e);
            return new DownloadedProject(null, downloadError(e));
        }
        try {
            var project = ProjectResolver.getInstance().resolve(unpacked(archive));
            if (project == null) {
                return new DownloadedProject(null,
                        error("'%s'%s is not an OpenL project.".formatted(coordinates, ofDependency)));
            }
            if (name != null && !name.equals(project.getName())) {
                return new DownloadedProject(null,
                        error("'%s' is the project '%s', not the dependency '%s'.".formatted(coordinates,
                                project.getName(),
                                name)));
            }
            return new DownloadedProject(project, null);
        } catch (IOException | ProjectResolvingException e) {
            log.warn("Cannot read the project{} downloaded from '{}'.", ofDependency, coordinates, e);
            return new DownloadedProject(null,
                    error("Cannot read the project%s downloaded from '%s': %s".formatted(ofDependency,
                            coordinates,
                            e.getMessage())));
        }
    }

    /**
     * The folder the archive is unpacked into, beside it. A new version of the archive, as a snapshot gets, is
     * unpacked into a folder of its own, so a class loader reading the previous one keeps its files.
     */
    private Path unpacked(Path archive) throws IOException {
        var name = archive.getFileName().toString();
        var baseName = name.endsWith("." + ZIP) ? name.substring(0, name.length() - ZIP.length() - 1) : name;
        var folder = archive.resolveSibling(baseName + "-" + Files.getLastModifiedTime(archive).toMillis());
        if (Files.isDirectory(folder)) {
            // Unpacked already: the folder appears whole, moved in once unpacked
            return folder;
        }
        synchronized (extractLock) {
            if (!Files.isDirectory(folder)) {
                var temp = Files.createTempDirectory(archive.getParent(), baseName + "-");
                try {
                    ZipUtils.extractAll(archive.toFile(), temp.toFile());
                    Files.move(temp, folder, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    if (!Files.isDirectory(folder)) {
                        throw e;
                    }
                    // Another instance sharing the folder unpacked it meanwhile
                    log.debug("The archive '{}' is unpacked already.", archive, e);
                } finally {
                    FileUtils.deleteQuietly(temp);
                }
            }
        }
        return folder;
    }

    /**
     * The coordinates of the downloaded project unpacked into the folder.
     *
     * <p>A project is unpacked beside its archive, in the folder of its version of the local repository, so the
     * coordinates are told by where the folder is.
     *
     * @param folder the folder of a project
     * @return the coordinates, or {@code null} for a folder that holds no project downloaded as a plain {@code zip}
     */
    public @Nullable MavenCoordinates coordinatesOf(@Nullable Path folder) {
        if (folder == null) {
            return null;
        }
        var unpacked = folder.toAbsolutePath().normalize();
        if (!unpacked.startsWith(localRepository)) {
            return null;
        }
        var path = localRepository.relativize(unpacked);
        var count = path.getNameCount();
        if (count < 4) {
            return null;
        }
        var version = path.getName(count - 2).toString();
        var artifactId = path.getName(count - 3).toString();
        // The folder of a plain archive alone: one of another extension or with a classifier is no such project
        if (!path.getFileName().toString().matches(Pattern.quote(artifactId + "-" + version + "-") + "\\d+")) {
            return null;
        }
        var groupId = path.subpath(0, count - 3).toString().replace(path.getFileSystem().getSeparator(), ".");
        return new MavenCoordinates(groupId, artifactId, version);
    }

    /**
     * Reads coordinates as the OpenL Maven Plugin does: {@code groupId:artifactId[:extension[:classifier]]:version},
     * the extension {@code zip} when it is left out.
     *
     * <p>Each part holds letters, digits and {@code _ . + -} only, and none starts with a dot, so the coordinates name
     * no file outside the repository.
     *
     * @return the artifact, or {@code null} when the coordinates are not valid
     */
    public static @Nullable Artifact artifactOf(String coordinates) {
        var parts = coordinates.trim().split(":", -1);
        if (parts.length < 3 || parts.length > 5 || !Arrays.stream(parts).allMatch(MavenDependencyResolver::isPart)) {
            return null;
        }
        var extension = parts.length >= 4 ? parts[2] : ZIP;
        var classifier = parts.length == 5 ? parts[3] : "";
        return new DefaultArtifact(parts[0], parts[1], classifier, extension, parts[parts.length - 1]);
    }

    private static boolean isPart(String part) {
        return COORDINATE_PART.matcher(part).matches();
    }

    private RepositorySystemSession.CloseableSession newSession() {
        return new SessionBuilderSupplier(system()).get()
                .withLocalRepositoryBaseDirectories(localRepository)
                // A failure is kept in memory for a while; the local repository does not keep it, so a library put
                // into the repository later is found.
                .setResolutionErrorPolicy(new SimpleResolutionErrorPolicy(false, false))
                // A repository that does not answer fails the compilation in a minute, not in half an hour
                .setConfigProperty(ConfigurationProperties.CONNECT_TIMEOUT, CONNECT_TIMEOUT_MILLIS)
                .setConfigProperty(ConfigurationProperties.REQUEST_TIMEOUT, REQUEST_TIMEOUT_MILLIS)
                // Every artifact is asked for, whatever the prefixes the repository publishes
                .setConfigProperty(PREFIXES_FILTER, false)
                // Only the one repository set is read, not those the POMs of the dependencies declare, Maven Central
                // of the super POM among them
                .setIgnoreArtifactDescriptorRepositories(true)
                // Every file a resolution reads is used: a library, an archive, and the POMs its dependencies are
                // worked out from, which a cleanup must not take away from under the files it keeps.
                .withRepositoryListener(new AbstractRepositoryListener() {
                    @Override
                    public void artifactResolved(RepositoryEvent event) {
                        var path = event.getPath();
                        if (path != null && event.getExceptions().isEmpty()) {
                            local.markUsed(path);
                        }
                    }
                })
                // What the repository missed a while ago is not asked for again
                .withRepositoryListener(missing)
                .build();
    }

    private RepositorySystem system() {
        var current = system.get();
        if (current == null) {
            synchronized (systemLock) {
                current = system.get();
                if (current == null) {
                    current = new JdkRepositorySystemSupplier(missing).get();
                    system.set(current);
                }
            }
        }
        return current;
    }

    @Override
    public void destroy() {
        var current = system.get();
        if (current != null) {
            current.shutdown();
        }
    }

    private static OpenLMessage downloadError(Exception e) {
        return downloadProblem(e, Severity.ERROR);
    }

    private static OpenLMessage downloadProblem(Exception e, Severity severity) {
        return new OpenLMessage("Cannot download a Maven dependency: " + e.getMessage(), severity);
    }

    private static OpenLMessage error(String summary) {
        return new OpenLMessage(summary, Severity.ERROR);
    }

    /**
     * Libraries downloaded for a project.
     *
     * @param files    the files of the libraries found, each with the libraries it needs at runtime
     * @param provided the files of the libraries the application running the project provides, which OpenL Studio
     *                 does not ship itself
     * @param messages what went wrong
     */
    public record Libraries(List<Path> files, List<Path> provided, Collection<OpenLMessage> messages) {
        static final Libraries NONE = new Libraries(List.of(), List.of(), List.of());
    }

    /**
     * An OpenL project downloaded for a dependency.
     *
     * @param project the project, or {@code null} when it cannot be downloaded or read
     * @param problem why there is no project, or {@code null} when nothing went wrong
     */
    public record DownloadedProject(@Nullable ProjectDescriptor project, @Nullable OpenLMessage problem) {
        static final DownloadedProject NONE = new DownloadedProject(null, null);
    }

    /**
     * The OpenL projects a {@code pom.xml} depends on.
     *
     * @param coordinatesByName the coordinates of the archive of each project, by the name its {@code rules.xml} gives
     * @param messages          what went wrong
     */
    public record PomProjects(Map<String, String> coordinatesByName, Collection<OpenLMessage> messages) {
        static final PomProjects NONE = new PomProjects(Map.of(), List.of());
    }

    /** What the projects of a {@code pom.xml} are kept by: its text. */
    private record PomProjectsKey(ProjectPom pom) {
    }

    /**
     * What the modules of a build are kept by: the text and the path of its topmost parent, whichever version of a
     * module asks, since each module of a design repository has the version of its own last change.
     */
    private record ReactorKey(String text, String path) {
    }

    /** What libraries are kept by: the coordinates {@code rules.xml} names and the {@code pom.xml}, if any. */
    private record LibrariesKey(List<String> coordinates, @Nullable ProjectPom pom, boolean withProvided) {
    }

    /** What a downloaded project is kept by: the name it must have, if any, and its coordinates. */
    record ProjectKey(@Nullable String name, String coordinates) {
    }

    /** An answer, being resolved or found, and until when it is kept. */
    private record Cached<T>(CompletableFuture<T> answer, Instant validUntil) {

        /** Whether the answer is found and its period has passed: a resolution under way is kept. */
        boolean isExpired(Instant now) {
            return answer.isDone() && !validUntil.isAfter(now);
        }
    }

    /**
     * Transports the files with the HTTP client of the JDK, so no other HTTP library is needed, and does not ask for
     * what the repository missed a while ago.
     */
    private static final class JdkRepositorySystemSupplier extends RepositorySystemSupplier {
        private final MissingArtifacts missing;

        private JdkRepositorySystemSupplier(MissingArtifacts missing) {
            this.missing = missing;
        }

        @Override
        protected Map<String, RemoteRepositoryFilterSource> createRemoteRepositoryFilterSources() {
            var sources = new HashMap<>(super.createRemoteRepositoryFilterSources());
            sources.put("missing", missing);
            return sources;
        }

        @Override
        protected Map<String, TransporterFactory> createTransporterFactories() {
            var factories = new HashMap<String, TransporterFactory>();
            factories.put(FileTransporterFactory.NAME, new FileTransporterFactory());
            factories.put(JdkTransporterFactory.NAME,
                    new JdkTransporterFactory(getChecksumExtractor(), getPathProcessor()));
            return factories;
        }
    }

    /**
     * Selects the provided libraries that OpenL Studio does not ship.
     *
     * <p>The repository gets no request for the other libraries, not even for the POM.
     */
    private record MissingLibraries() implements DependencySelector {

        @Override
        public boolean selectDependency(Dependency dependency) {
            return isMissing(dependency.getArtifact());
        }

        @Override
        public DependencySelector deriveChildSelector(DependencyCollectionContext context) {
            return this;
        }

        static boolean isMissing(Artifact artifact) {
            return EffectivePom.isProvidedLibrary(artifact) && !ShippedLibraries.contains(artifact);
        }
    }
}
