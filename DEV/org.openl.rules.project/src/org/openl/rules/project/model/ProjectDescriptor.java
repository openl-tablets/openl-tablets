package org.openl.rules.project.model;

import static org.openl.rules.project.model.ProjectDependencyDescriptor.DEPENDENCY_TAG;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.Cleaner;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import org.openl.excel.parser.markdown.MarkdownReader;
import org.openl.util.CollectionUtils;
import org.openl.util.FileTool;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;
import org.openl.util.OS;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.util.StringUtils;
import org.openl.util.formatters.FileNameFormatter;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlRootElement(name = "project")
@Getter
@Setter
@Slf4j
public class ProjectDescriptor {
    @XmlJavaTypeAdapter(CollapsedStringAdapter2.class)
    private String name;
    private String comment;
    @XmlTransient
    private Path projectFolder;
    @XmlElement(name = "modules")
    @XmlJavaTypeAdapter(ModulesAdapter.class)
    private List<Module> modules = new ArrayList<>();
    @XmlElement(name = "classpath")
    @XmlJavaTypeAdapter(ClasspathAdapter.class)
    private List<String> classpath = new ArrayList<>();
    private OpenAPI openapi;

    @XmlElementWrapper(name = "dependencies")
    @XmlElement(name = DEPENDENCY_TAG)
    private List<ProjectDependencyDescriptor> dependencies;
    @XmlElement(name = "properties-file-name-pattern")
    private String[] propertiesFileNamePatterns;
    @XmlElement(name = "properties-file-name-processor")
    private String propertiesFileNameProcessor;

    /**
     * Project-level filter for controlling which methods are included in the generated service interface.
     * <p>
     * Unlike module-level filters which use regex patterns against full method signatures,
     * this filter uses glob-style patterns ({@code *} and {@code ?}) matched against method names only,
     * making it simpler for users to configure.
     */
    @XmlElement(name = "exposed-methods")
    private ExposedMethods exposedMethods;

    /** Lazy classpath URL cache; computed by {@link #getClassPathUrls()}, not exposed via Lombok. */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlTransient
    private final AtomicReference<URL[]> classPathUrls = new AtomicReference<>();

    private static final Cleaner CLASSPATH_CLEANER = Cleaner.create();

    /** Temp jars extracted from nested archive classpath entries; deleted by {@link #releaseClassPath()} or on GC. */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlTransient
    private final ClassPathTempFiles classPathTempFiles = new ClassPathTempFiles();

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlTransient
    private boolean classPathCleanupRegistered;

    public String getRelativeUri() {
        var parent = projectFolder.getParent();
        if (parent == null) {
            return projectFolder.toUri().toString();
        }
        return parent.toUri().relativize(projectFolder.toUri()).toString();
    }

    public URL[] getClassPathUrls() {
        if (projectFolder == null) {
            return new URL[]{};
        }
        URL projectUrl;
        try {
            projectUrl = resolveProjectUrl();
        } catch (MalformedURLException e) {
            return new URL[]{};
        }
        var urlsArray = classPathUrls.get();
        if (urlsArray == null) {
            synchronized (this) {
                urlsArray = classPathUrls.get();
                if (urlsArray == null) {
                    urlsArray = resolveClassPathUrls(projectUrl);
                    classPathUrls.set(urlsArray);
                    if (!classPathCleanupRegistered && !classPathTempFiles.isEmpty()) {
                        CLASSPATH_CLEANER.register(this, classPathTempFiles);
                        classPathCleanupRegistered = true;
                    }
                }
            }
        }
        return urlsArray;
    }

    private URL resolveProjectUrl() throws MalformedURLException {
        var projectUrl = projectFolder.toUri().normalize().toURL();
        var file = projectUrl.getPath();
        // jar URLs must be ended with '!/' or '/' for proper URLClassLoader work
        if (!"jar".equals(projectUrl.getProtocol()) || file.endsWith("/")) {
            return projectUrl;
        }
        String suffix;
        if (file.contains("!/")) {
            // we are inside jar/zip file like: jar:///file.zip!/project
            // so needs to add '/' to the end
            suffix = "/";
        } else {
            // projectUrl points to jar/zip file like: jar:///file.zip
            // so needs to add '!/' to the end
            suffix = "!/";
        }
        return new URL(projectUrl.getProtocol(), projectUrl.getHost(), projectUrl.getPort(), file + suffix, null);
    }

    private URL[] resolveClassPathUrls(URL projectUrl) {
        var urls = new ArrayList<URL>();
        urls.add(projectUrl);
        var originalUrls = new ArrayList<URL>(urls);
        for (String path : processClasspathPathPatterns()) {
            var entry = toClassPathEntry(projectUrl, path.replace('\\', '/'));
            if (entry != null && originalUrls.stream().noneMatch(url -> url.sameFile(entry.originalUrl()))) {
                originalUrls.add(entry.originalUrl());
                urls.add(entry.url());
            }
        }
        return urls.toArray(new URL[0]);
    }

    /**
     * Resolves a classpath path, either absolute or relative to the project.
     *
     * @return the classpath entry, or {@code null} when the path is not a valid URL
     */
    private @Nullable ClassPathEntry toClassPathEntry(URL projectUrl, String path) {
        try {
            var url = new URL(path.startsWith("/") ? "file://" + path : path).toURI().normalize().toURL();
            return new ClassPathEntry(url, url);
        } catch (URISyntaxException | MalformedURLException e1) {
            return toRelativeClassPathEntry(projectUrl, path);
        }
    }

    private @Nullable ClassPathEntry toRelativeClassPathEntry(URL projectUrl, String path) {
        URL url;
        try {
            url = new URL(projectUrl.getProtocol(),
                    projectUrl.getHost(),
                    projectUrl.getPort(),
                    projectUrl.getPath() + (projectUrl.getPath().endsWith("/") ? "" : "/") + path,
                    null).toURI().normalize().toURL();
        } catch (URISyntaxException | MalformedURLException e2) {
            return null;
        }
        if ("jar".equals(url.getProtocol()) && "jar".equals(FileUtils.getExtension(path))) {
            return new ClassPathEntry(extractNestedJar(url, path), url);
        }
        return new ClassPathEntry(url, url);
    }

    /**
     * A classpath entry.
     *
     * @param url         the URL to load classes from, a temporary copy for a jar nested in an archive
     * @param originalUrl the URL the entry is located at, which tells duplicated entries apart
     */
    private record ClassPathEntry(URL url, URL originalUrl) {
    }

    /**
     * Copies a jar that a project archive holds to a temporary file, so that a class loader can read it.
     * <p>
     * The copy is deleted together with the other temporary jars of the project.
     *
     * @param url  the URL of the jar inside the project archive
     * @param path the classpath entry naming the jar
     * @return the URL of the copy, or the given URL when the archive holds no such jar
     */
    private URL extractNestedJar(URL url, String path) {
        try {
            Path temp = FileTool.createTempFile("tmp-" + FileUtils.getBaseName(path) + "-",
                    FileUtils.getExtension(path));
            classPathTempFiles.add(temp);
            try (var is = url.openStream()) {
                Files.copy(is, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            return temp.toUri().normalize().toURL();
        } catch (FileNotFoundException ignored) {
            // do nothing. It's OK
            return url;
        } catch (IOException e) {
            throw RuntimeExceptionWrapper.wrap(e);
        }
    }

    /**
     * Deletes the temporary jars that {@link #getClassPathUrls()} extracts from nested archive classpath entries and
     * drops the cached classpath URLs.
     *
     * <p>The extracted jars must stay on disk while the class loader built from the classpath URLs is in use, so call
     * this only after that class loader is released. A later {@link #getClassPathUrls()} call recomputes the classpath.
     */
    public synchronized void releaseClassPath() {
        classPathTempFiles.run();
        classPathUrls.set(null);
    }

    /**
     * Holds the temp jars {@link #getClassPathUrls()} extracts from nested archive classpath entries and deletes them
     * when run — either explicitly via {@link #releaseClassPath()} or, for callers that never release, when the owning
     * descriptor is garbage-collected. Keeps no reference back to the descriptor, so it never blocks its collection.
     */
    private static final class ClassPathTempFiles implements Runnable {

        private final List<Path> files = new ArrayList<>();

        synchronized void add(Path file) {
            files.add(file);
        }

        synchronized boolean isEmpty() {
            return files.isEmpty();
        }

        @Override
        public synchronized void run() {
            var failed = new ArrayList<Path>();
            for (Path file : files) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    log.warn("Failed to delete temporary classpath file '{}'.", file, e);
                    failed.add(file);
                }
            }
            // Keep only the files that failed to delete so a later run() (e.g. on GC) can retry them.
            files.clear();
            files.addAll(failed);
        }
    }

    private static final List<String> DEFAULT_CLASSPATH = List.of("groovy/", "lib/*.jar");

    /**
     * Returns the classpath entries a project uses when {@code rules.xml} declares none.
     *
     * <p>These cover the {@code groovy/} sources and the jars under {@code lib/}.
     */
    public static List<String> defaultClasspath() {
        return DEFAULT_CLASSPATH;
    }

    private Set<String> processClasspathPathPatterns() {
        var pathEntries = new HashSet<String>();
        var entries = CollectionUtils.isEmpty(classpath) ? DEFAULT_CLASSPATH : this.classpath;
        for (String pathEntry : entries) {
            var path = pathEntry.replace('\\', '/').trim();
            if (path.startsWith("./")) {
                path = path.substring(2);
            }
            if (path.contains("*") || path.contains("?")) {
                resolve(projectFolder, pathEntries, path, projectFolder);
            } else {
                // without wildcard path
                pathEntries.add(toPathEntry(path));
            }
        }
        return pathEntries;
    }

    /**
     * Returns the path of a folder with the trailing slash, and the path of a file as is.
     */
    private String toPathEntry(String path) {
        if (path.endsWith("/")) {
            // it is a folder
            return path;
        }
        var file = new File(path);
        if ((file.isAbsolute() && file.isDirectory()) || Files.isDirectory(projectFolder.resolve(path))) {
            // it is a folder
            return path + "/";
        }
        // it is a file
        return path;
    }

    private void resolve(Path folder, Collection<String> pathEntries, String pathPattern, Path rootFolder) {
        try {
            Files.walkFileTree(folder, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isDirectory()) {
                        return FileVisitResult.CONTINUE;
                    }
                    var relativePath = rootFolder.relativize(file).toString();
                    relativePath = relativePath.replace('\\', '/');
                    if (FileUtils.pathMatches(pathPattern, relativePath)) {
                        pathEntries.add(relativePath);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw RuntimeExceptionWrapper.wrap(e);
        }
    }

    @Override
    public String toString() {
        return "ProjectDescriptor{" + "name='" + name + '\'' + '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ProjectDescriptor that)) {
            return false;
        }
        return Objects.equals(name, that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name);
    }

    public static final String FILE_NAME = "rules.xml";
    private static final JAXBSerializer SERIALIZER = new JAXBSerializer(ProjectDescriptor.class);

    public ProjectDescriptor expand() throws IOException {
        return expand(file -> false);
    }

    /**
     * Completes the descriptor read from the project folder: names the project and its modules, and finds the
     * modules a path with a wildcard declares.
     *
     * <p>A module named after its file gets the last folders of its path when another module has that name too,
     * as {@link ModuleNames#nameApart} tells. A name declared in rules.xml is kept as it is.
     *
     * <p>No module is found in an ignored file or folder, such as the output folder of a build.
     *
     * @param ignored tells the files and the folders of the project no module is found in
     */
    public ProjectDescriptor expand(Predicate<Path> ignored) throws IOException {
        fillProjectName();
        fillModulesByPattern(ignored);

        var namedByTheEngine = Collections.<Module>newSetFromMap(new IdentityHashMap<>());
        getModules().stream()
                .filter(module -> StringUtils.isBlank(module.getName()) || module.getWildcardRulesRootPath() != null)
                .forEach(namedByTheEngine::add);
        for (Module module : getModules()) {
            module.setProject(this);
            if (module.getMethodFilter() == null) {
                module.setMethodFilter(new MethodFilter());
            }
            if (module.getMethodFilter().getExcludes() == null) {
                module.getMethodFilter().setExcludes(new HashSet<>());
            } else {
                // Remove empty nodes
                module.getMethodFilter().getExcludes().removeAll(Arrays.asList("", null));
            }

            if (module.getMethodFilter().getIncludes() == null) {
                module.getMethodFilter().setIncludes(new HashSet<>());
            } else {
                // Remove empty nodes
                module.getMethodFilter().getIncludes().removeAll(Arrays.asList("", null));
            }

            if (StringUtils.isBlank(module.getRulesRootPath())) {
                continue;
            }
            var path = module.getRulesRootPath();
            module.setName(module.getResolvedName());
            Path modulePath = Path.of(path);
            if (modulePath.isAbsolute()) {
                module.setRulesRootPath(FileNameFormatter.normalizePath(projectFolder.relativize(modulePath)));
            }
        }
        ModuleNames.nameApart(getModules(), namedByTheEngine::contains);
        return this;
    }

    /**
     * Path patterns for the modules discovered when rules.xml declares none: every {@code .xlsx} file under
     * the {@code rules/} and {@code tests/} directories.
     */
    private static final List<String> DEFAULT_MODULE_PATHS = List.of("rules/**/*.xlsx", "tests/**/*.xlsx");

    /**
     * Returns the modules discovered by default when rules.xml declares no modules.
     *
     * <p>These cover every {@code .xlsx} file under the {@code rules/} and {@code tests/} directories.
     *
     * <p>Each call returns fresh {@link Module} instances, so callers may modify or persist them freely.
     */
    public static List<Module> defaultModules() {
        return DEFAULT_MODULE_PATHS.stream().map(path -> {
            var module = new Module();
            module.setRulesRootPath(path);
            return module;
        }).toList();
    }

    private void fillModulesByPattern(Predicate<Path> ignored) throws IOException {
        var readModules = getModules();
        if (readModules.isEmpty()) {
            readModules = defaultModules();
        }
        var processedModules = new ArrayList<Module>(readModules.size());
        // Process modules without wildcard path
        for (var module : readModules) {
            if (!module.isModuleWithWildcard()) {
                processedModules.add(module);
            }
        }
        // Process modules with wildcard path
        for (Module module : readModules) {
            if (module.isModuleWithWildcard()) {
                var newModules = getAllModulesMatchingPathPattern(module, module.getRulesRootPath(), ignored).stream()
                        .filter(m -> !containsInProcessedModules(processedModules, m, getProjectFolder()))
                        .toList();
                processedModules.addAll(newModules);
            }
        }

        setModules(processedModules);
    }

    private void fillProjectName() {
        if (StringUtils.isNotBlank(getName())) {
            return;
        }
        setName(resolveName(getName(), getProjectFolderName()));
    }

    private String getProjectFolderName() {
        var projectFolderName = getProjectFolder().getFileName();
        if (projectFolderName != null) {
            return projectFolderName.toString();
        }
        var path = getProjectFolder().toUri().getSchemeSpecificPart();
        return FileUtils.getBaseName(path.substring(0, path.length() - 2));
    }

    /**
     * Returns the project name, or the folder name when the descriptor has no name.
     *
     * A project without a name in rules.xml is named after its folder.
     *
     * @param name       project name from the descriptor, may be blank
     * @param folderName project folder name
     * @return the resolved project name
     */
    public static @NonNull String resolveName(@Nullable String name, @NonNull String folderName) {
        return name == null || name.isBlank() ? folderName : name;
    }

    private boolean containsInProcessedModules(Collection<Module> modules, Module m, Path projectRoot) {
        final var targetModulePath = projectRoot.resolve(m.getRulesRootPath());

        for (Module module : modules) {
            var modulePath = projectRoot.resolve(module.getRulesRootPath());
            if (targetModulePath.equals(modulePath)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves modules matched by a path pattern.
     *
     * <p>A matched file is a module, and so is a matched folder that holds a Markdown file of a table, a file whose
     * front matter has the {@code table} key, in it or in a sub-folder: a module written as a folder of Markdown files.
     * A folder holding only documentation, such as a {@code README.md} or the pages of a site, is no module. The
     * Markdown files of a module folder belong to its module and are not matched on their own, nor are its sub-folders;
     * a workbook in it is matched as anywhere.
     *
     * <p>Matches are returned in path order so the module order is stable across file systems.
     */
    public List<Module> getAllModulesMatchingPathPattern(Module module, String pathPattern) throws IOException {
        return getAllModulesMatchingPathPattern(module, pathPattern, file -> false);
    }

    /**
     * Resolves modules matched by a path pattern, finding none in an ignored file or folder.
     *
     * <p>Matches are returned in path order so the module order is stable across file systems.
     *
     * @param ignored tells the files and the folders of the project no module is found in
     */
    public List<Module> getAllModulesMatchingPathPattern(Module module,
                                                         String pathPattern,
                                                         Predicate<Path> ignored) throws IOException {
        var rootPath = getProjectFolder();
        var finder = new ModuleFinder(rootPath, pathPattern.trim(), ignored);
        Files.walkFileTree(rootPath, finder);
        var matchedModules = new ArrayList<Module>();
        finder.found.forEach(found -> matchedModules.add(matchedModule(module, pathPattern, found.path(),
                found.name())));
        matchedModules.sort(Comparator.comparing(Module::getRulesRootPath));
        return matchedModules;
    }

    /** A module a path pattern matched, set up as the module declaring the pattern. */
    private Module matchedModule(Module module, String pathPattern, String relativePath, String name) {
        var m = new Module();
        m.setProject(this);
        m.setRulesRootPath(relativePath);
        m.setName(name);
        m.setMethodFilter(module.getMethodFilter());
        if (module.getWebstudioConfiguration() != null) {
            var webstudioConfiguration = new WebstudioConfiguration();
            webstudioConfiguration
                    .setCompileThisModuleOnly(module.getWebstudioConfiguration().isCompileThisModuleOnly());
            m.setWebstudioConfiguration(webstudioConfiguration);
        }
        m.setWildcardRulesRootPath(pathPattern);
        return m;
    }

    /**
     * The walk of the project folder that finds the files and the folders a path pattern matches as modules.
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class ModuleFinder extends SimpleFileVisitor<Path> {

        private final Path root;
        private final String pattern;
        private final Predicate<Path> ignored;
        /** The modules found: the path of each in the project, and its name. */
        private final List<Found> found = new ArrayList<>();
        /** The Markdown module folder the walk is in, or {@code null} outside any. */
        private @Nullable Path moduleFolder;
        /** The folders found to hold no Markdown file of a table, so that none of their sub-folders is searched. */
        private final Set<Path> withoutTables = new HashSet<>();

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
            if (ignored.test(dir)) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            var relativePath = relative(dir);
            if (moduleFolder == null && !relativePath.isEmpty() && FileUtils.pathMatches(pattern, relativePath)
                    && holdsTable(dir)) {
                found.add(new Found(relativePath, dir.getFileName().toString()));
                moduleFolder = dir;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, @Nullable IOException exc) throws IOException {
            if (dir.equals(moduleFolder)) {
                moduleFolder = null;
            }
            return super.postVisitDirectory(dir, exc);
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            var relativePath = relative(file);
            // A Markdown file of a module folder belongs to its module
            var ofModuleFolder = moduleFolder != null && FileTypeHelper.isMarkdownFile(file.toString());
            if (!ofModuleFolder && FileUtils.pathMatches(pattern, relativePath) && !ignored.test(file)
                    && isNotTemporaryFile(file)) {
                found.add(new Found(relativePath, FileUtils.getBaseName(file.toAbsolutePath().toString())));
            }
            return FileVisitResult.CONTINUE;
        }

        private String relative(Path path) {
            return root.relativize(path).toString().replace("\\", "/");
        }

        /**
         * Whether a folder holds a Markdown file of a table not ignored, in it or in a sub-folder. Only a folder the
         * pattern matches is searched, and the search stops at the first such file.
         */
        private boolean holdsTable(Path folder) throws IOException {
            for (var parent = folder.getParent(); parent != null && parent.startsWith(root);
                 parent = parent.getParent()) {
                if (withoutTables.contains(parent)) {
                    return false;
                }
            }
            boolean held;
            try (var files = Files.find(folder, Integer.MAX_VALUE,
                    (path, attributes) -> attributes.isRegularFile() && FileTypeHelper.isMarkdownFile(path.toString())
                            && !ignored.test(path))) {
                held = files.anyMatch(ModuleFinder::isTableFile);
            }
            if (!held) {
                withoutTables.add(folder);
            }
            return held;
        }

        /** Whether a Markdown file holds a table, read from a stream whose caller passes its error on. */
        @SneakyThrows
        private static boolean isTableFile(Path file) {
            return MarkdownReader.holdsTable(file);
        }

        private static boolean isNotTemporaryFile(Path file) throws IOException {
            if (FileTypeHelper.isLockFile(file.getFileName().toString())) {
                return false;
            }
            if (OS.isWindows() && Files.isHidden(file)) {
                OutputStream os = null;
                try {
                    os = Files.newOutputStream(file, StandardOpenOption.APPEND);
                } catch (Exception unused) {
                    return false;
                } finally {
                    IOUtils.closeQuietly(os);
                }
            }
            return true;
        }
    }

    /**
     * A module a path pattern matched.
     *
     * @param path the path of its file or folder in the project, written with {@code /}
     * @param name the name of the module
     */
    private record Found(String path, String name) {
    }

    /**
     * Reads the descriptor of a project.
     *
     * <p>The path is the folder of the project or its descriptor file.
     *
     * <p>A file that is not well-formed, such as one still being written, is logged in one line that names it.
     *
     * @param path the folder of the project or its descriptor file
     * @return the descriptor, or {@code null} when there is no descriptor file or it cannot be read
     */
    public static @Nullable ProjectDescriptor read(Path path) {
        var file = fileOf(path);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (var in = Files.newInputStream(file)) {
            return unmarshal(in, file);
        } catch (JAXBException e) {
            log.warn("Failed to parse '{}': {}", file, reasonOf(e));
            return null;
        } catch (NoSuchFileException e) {
            log.debug("'{}' is deleted before it is read.", file);
            return null;
        } catch (IOException e) {
            log.warn("Failed to read '{}'.", file, e);
            return null;
        }
    }

    /**
     * Reads the descriptor of a project, telling why it cannot be read.
     *
     * <p>The path is the folder of the project or its descriptor file.
     *
     * @param path the folder of the project or its descriptor file
     * @return the descriptor
     * @throws NoSuchFileException when there is no descriptor file
     * @throws IOException         when the file cannot be read or is not a valid descriptor; the message of one that
     *                             is not valid names the file by its name, and the reason
     */
    public static ProjectDescriptor load(Path path) throws IOException {
        var file = fileOf(path);
        try (var in = Files.newInputStream(file)) {
            return unmarshal(in, file);
        } catch (JAXBException e) {
            throw new IOException("Failed to parse '%s': %s".formatted(file.getFileName(), reasonOf(e)), e);
        }
    }

    private static Path fileOf(Path path) {
        return Files.isDirectory(path) ? path.resolve(FILE_NAME) : path;
    }

    private static ProjectDescriptor unmarshal(InputStream in, Path file) throws JAXBException {
        var descriptor = (ProjectDescriptor) SERIALIZER.unmarshal(in);
        descriptor.setProjectFolder(file.getParent());
        return descriptor;
    }

    /**
     * Reads a descriptor.
     *
     * <p>A content that is not a valid descriptor is logged in one line.
     *
     * @return the descriptor, or {@code null} when the content is not a valid descriptor
     */
    public static @Nullable ProjectDescriptor read(InputStream in) {
        return read(in, FILE_NAME);
    }

    /**
     * Reads a descriptor, naming the file it comes from when the content is not a valid descriptor.
     *
     * <p>A content that is not a valid descriptor, such as one still being written, is logged in one line that names
     * the file.
     *
     * @param in   the content of the descriptor
     * @param name the file the content comes from, such as its path in a repository
     * @return the descriptor, or {@code null} when the content is not a valid descriptor
     */
    public static @Nullable ProjectDescriptor read(InputStream in, String name) {
        try {
            return (ProjectDescriptor) SERIALIZER.unmarshal(in);
        } catch (JAXBException e) {
            log.warn("Failed to parse '{}': {}", name, reasonOf(e));
            return null;
        }
    }

    /**
     * Tells why a descriptor is not parsed: the line and the column of the error when the parser gives them, and the
     * message of the parser.
     */
    private static String reasonOf(JAXBException e) {
        var cause = Objects.requireNonNullElse(e.getLinkedException(), e);
        if (cause instanceof SAXParseException parse) {
            return "line %d, column %d: %s".formatted(parse.getLineNumber(),
                    parse.getColumnNumber(),
                    parse.getMessage());
        }
        return Objects.requireNonNullElse(cause.getMessage(), cause.toString());
    }

    /**
     * Reads the name a descriptor declares, without reading the rest of it.
     *
     * <p>The spaces in the name are collapsed and trimmed, as the whole descriptor is read: a name written as
     * {@code "Claim "} is the name {@code "Claim"}. A descriptor that declares no name gives an empty name.
     *
     * <p>A content that is not well-formed XML, such as a descriptor still being written, gives no name and is not
     * logged.
     *
     * @param in the content of a descriptor
     * @return the name, or {@code null} when the content is not well-formed XML
     */
    public static @Nullable String readName(InputStream in) {
        try {
            // The parser of the JDK, whatever library on the class path offers another one: it knows the settings below
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setNamespaceAware(true);
            // A DOCTYPE is read as JAXB reads it, but no external DTD, schema or entity is loaded
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            // Not well-formed content is told by the exception alone, neither printed nor logged
            builder.setErrorHandler(new DefaultHandler());
            var document = builder.parse(in);
            return XPathFactory.newDefaultInstance().newXPath().evaluate("normalize-space(/project/name)", document);
        } catch (ParserConfigurationException | SAXException | IOException | XPathExpressionException e) {
            return null;
        }
    }

    public byte[] toBytes() {
        var outputStream = new ByteArrayOutputStream();
        try {
            SERIALIZER.marshal(this, outputStream);
        } catch (JAXBException e) {
            throw new IllegalStateException(e);
        }
        return outputStream.toByteArray();
    }

    @SuppressWarnings("unused")
    private void beforeMarshal(Marshaller marshaller) {
        name = StringUtils.trimToNull(name);
        comment = StringUtils.trimToNull(comment);
        propertiesFileNameProcessor = StringUtils.trimToNull(propertiesFileNameProcessor);
        if (propertiesFileNamePatterns != null) {
            var trimmed = Arrays.stream(propertiesFileNamePatterns)
                    .filter(StringUtils::isNotBlank)
                    .toArray(String[]::new);
            propertiesFileNamePatterns = trimmed.length == 0 ? null : trimmed;
        }
        if (classpath != null) {
            classpath.replaceAll(StringUtils::trimToNull);
            classpath.removeIf(Objects::isNull);
            if (classpath.isEmpty()) {
                classpath = null;
            }
        }
        if (dependencies != null && dependencies.isEmpty()) {
            dependencies = null;
        }
        if (OpenAPI.isEmpty(openapi) || OpenAPI.isDefault(openapi)) {
            openapi = null;
        }
        if (ExposedMethods.isEmpty(exposedMethods)) {
            exposedMethods = null;
        }
        dropModulesWithoutRulesRootPath();
    }

    private void dropModulesWithoutRulesRootPath() {
        if (modules != null) {
            modules.removeIf(m -> StringUtils.isBlank(m.getRulesRootPath()));
        }
    }

    /**
     * Wrapper holding the inner {@code <module>} elements of the {@code <modules>} block. Defined solely
     * so {@link ModulesAdapter} can convert between the wrapper-shape JAXB expects on the wire and the
     * plain {@code List<Module>} the model exposes.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    static class ModulesXml {
        @XmlElement(name = "module")
        List<Module> module;
    }

    /**
     * Maps an empty {@code <modules>} block to a {@code null} marshal result so JAXB omits the wrapper
     * entirely; conversely, a missing block unmarshals to an empty {@link ArrayList} so consumers never
     * see {@code null}.
     */
    static class ModulesAdapter extends XmlAdapter<ModulesXml, List<Module>> {
        @Override
        public List<Module> unmarshal(ModulesXml v) {
            return v == null || v.module == null ? new ArrayList<>() : v.module;
        }

        @Override
        public @Nullable ModulesXml marshal(List<Module> v) {
            if (v == null || v.isEmpty()) {
                return null;
            }
            var wrapper = new ModulesXml();
            wrapper.module = v;
            return wrapper;
        }
    }

    /**
     * Wrapper holding a single {@code <entry path="..."/>} element of the {@code <classpath>} block;
     * the {@code path} attribute is the wire shape consumed by {@link ClasspathAdapter}.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    static class ClasspathEntryXml {
        @XmlAttribute
        String path;
    }

    /**
     * Wrapper holding the inner {@code <entry>} elements of the {@code <classpath>} block. See
     * {@link ClasspathAdapter} for the role this plays.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    static class ClasspathXml {
        @XmlElement(name = "entry")
        List<ClasspathEntryXml> entry;
    }

    /**
     * Same null/empty contract as {@link ModulesAdapter} but for the {@code <classpath>} block.
     */
    static class ClasspathAdapter extends XmlAdapter<ClasspathXml, List<String>> {
        @Override
        public List<String> unmarshal(ClasspathXml v) {
            if (v == null || v.entry == null) {
                return new ArrayList<>();
            }
            var result = new ArrayList<String>(v.entry.size());
            for (var e : v.entry) {
                var path = StringUtils.trimToNull(e.path);
                if (path != null) {
                    result.add(path);
                }
            }
            return result;
        }

        @Override
        public @Nullable ClasspathXml marshal(List<String> v) {
            if (v == null || v.isEmpty()) {
                return null;
            }
            var wrapper = new ClasspathXml();
            wrapper.entry = new ArrayList<>(v.size());
            for (var path : v) {
                var entry = new ClasspathEntryXml();
                entry.path = path;
                wrapper.entry.add(entry);
            }
            return wrapper;
        }
    }
}
