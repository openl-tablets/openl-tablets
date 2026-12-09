package org.openl.rules.maven;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.ArtifactUtils;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Plugin;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.jspecify.annotations.Nullable;

import org.openl.CompiledOpenClass;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.message.Severity;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.types.NullOpenClass;
import org.openl.util.CollectionUtils;
import org.openl.util.FileUtils;
import org.openl.util.ZipUtils;

abstract class BaseOpenLMojo extends AbstractMojo {
    private static final String SKIP_PREFIX = "SKIP : ";

    private static final String SEPARATOR = "--------------------------------------------------";
    private static final Collection<String> OPENL_FILES = Arrays.asList(ProjectDescriptor.FILE_NAME, RulesDeploy.FILE_NAME);

    /**
     * Folder that contains all OpenL Tablets-related resources such as rules and project descriptor, for example,
     * ${project.basedir}/src/main/openl.
     *
     * @since 5.19.0
     */
    @Parameter(defaultValue = "${project.build.sourceDirectory}/../openl")
    File sourceDirectory;

    /**
     * Whether the project is packaged with its workbooks written as Markdown: every module read from a workbook
     * becomes a module folder of Markdown files, a table to a file. The {@code compile} goal writes this copy of the
     * project into {@link #markdownDirectory}, and the {@code package} goal packages it instead of the sources. A
     * workbook holding a table no Markdown file can hold stays as it is, and the build log names the table.
     * <p>
     * The copy holds no build folder of the project and no {@code pom.xml}, which the sources of a project kept in the
     * folder of its build hold; the build folder is the one the build names, not only {@code target}. A module whose
     * file lies in the build folder is no module of the copy, and the build log names it.
     * <p>
     * Off by default: the project is packaged as it is.
     *
     * @since 7.0.0
     */
    @Parameter(property = "openl.markdown", defaultValue = "false")
    boolean markdown;

    /**
     * Folder the {@code compile} goal writes the Markdown copy of the project into, see {@link #markdown}.
     *
     * @since 7.0.0
     */
    @Parameter(defaultValue = "${project.build.directory}/openl-markdown", required = true)
    File markdownDirectory;

    @Parameter(defaultValue = "${project}", readonly = true)
    protected MavenProject project;
    /**
     * Directory containing the generated artifact.
     */
    @Parameter(defaultValue = "${project.build.directory}/openl-workspace", required = true)
    protected File workspaceFolder;

    /**
     * The descriptor of this very plugin, injected by Maven. Used to discover the plugin's own GAV
     * (group/artifact/version) without hardcoding it — handy for both the OpenL-project detection in
     * {@link #isDisabled()} and for subclasses that need {@link PluginDescriptor#getVersion()} to embed
     * the plugin's version into their output (e.g. SCM commit messages in MigrateMojo).
     * <p>
     * It is effectively non-null field.
     * </p>
     */
    @Parameter(defaultValue = "${plugin}", readonly = true)
    protected PluginDescriptor plugin;

    // The artifacts of the project do not change while a goal runs, a new instance of the goal runs each execution.
    private @Nullable Map<Boolean, Set<Artifact>> splitArtifacts;

    String getSourceDirectory() {
        String path;
        try {
            path = sourceDirectory.getCanonicalPath();
        } catch (Exception e) {
            warn("The path to OpenL source directory cannot be converted in canonical form.");
            path = sourceDirectory.getPath();
        }
        info("OpenL source directory: ", path);
        if (!sourceDirectory.isDirectory() || CollectionUtils.isEmpty(sourceDirectory.list())) {
            warn("OpenL source directory is empty.");
        }
        return path;
    }

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        // Pom-less OpenL projects place rules.xml at the project basedir, not at the default
        // src/main/openl. Fall back to basedir whenever the configured sourceDirectory has no
        // rules.xml but the basedir does.
        var basedir = project.getBasedir();
        if (basedir != null
                && !new File(sourceDirectory, ProjectDescriptor.FILE_NAME).isFile()
                && new File(basedir, ProjectDescriptor.FILE_NAME).isFile()) {
            sourceDirectory = basedir;
        }
        if (isDisabled()) {
            return;
        }
        if (!isOpenLProject(project.getBuildPlugins(), sourceDirectory)) {
            info("This module is not an OpenL project. Skipping.");
            return;
        }

        info(SEPARATOR);
        info(getHeader());
        info(SEPARATOR);
        try {
            Collection<Artifact> dependencies = getDependentOpenLProjects();
            var hasDependencies = !dependencies.isEmpty();
            if (hasDependencies) {
                debug("Has ", dependencies.size(), " dependencies");
                for (Artifact artifact : dependencies) {
                    extractDependency(artifact);
                }
            }
            var openlRoot = getSourceDirectory();
            execute(openlRoot, hasDependencies);
        } catch (MojoFailureException ex) {
            throw ex; // skip
        } catch (Exception ex) {
            throw new MojoFailureException("Execution failure.", ex);
        } finally {
            info(SEPARATOR);
        }
    }

    /**
     * Extracts an OpenL project this project depends on into the workspace folder.
     * <p>
     * A project extracted before is kept while its archive stays the same. An archive built again, or another version
     * of it, replaces the extracted project, so no goal reads the rules of a previous build.
     */
    void extractDependency(Artifact artifact) throws IOException {
        var archive = artifact.getFile();
        var projectFolder = new File(workspaceFolder, artifact.getArtifactId());
        // The folder takes the time of the archive it holds, which tells whether the archive changed since.
        if (projectFolder.exists()) {
            if (projectFolder.lastModified() == archive.lastModified()) {
                return;
            }
            FileUtils.delete(projectFolder.toPath());
        }
        debug("Extract dependency ", artifact.getArtifactId());
        ZipUtils.extractAll(archive, projectFolder);
        if (!projectFolder.setLastModified(archive.lastModified())) {
            debug("Cannot set the time of '", projectFolder, "', the dependency is extracted again next time.");
        }
    }

    /**
     * Returns the compiled module that failed to load: a module without content, whose errors tell the module and the
     * cause of the failure.
     */
    static CompiledOpenClass failedModule(String moduleName, OpenLCompilationException e, ClassLoader classLoader) {
        var messages = new LinkedHashSet<OpenLMessage>();
        for (var openLMessage : OpenLMessagesUtils.newErrorMessages(e)) {
            var message = "Failed to load module '%s': %s".formatted(moduleName, openLMessage.getSummary());
            messages.add(new OpenLMessage(message, Severity.ERROR));
        }
        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(classLoader);
        try {
            return new CompiledOpenClass(NullOpenClass.the, messages);
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    // Implemented by every goal, whose steps throw many checked exceptions; execute() reports them as a failure.
    @SuppressWarnings("java:S112")
    abstract void execute(String sourcePath, boolean hasDependencies) throws Exception;

    boolean isDisabled() {
        return false;
    }

    /**
     * OpenL-project detector. Package-private so unit tests can drive both branches by passing a
     * {@code buildPlugins} list and a source directory directly. The plugin's own GAV is read from
     * the injected {@link #plugin} {@link PluginDescriptor}, so the plugin's coordinates are never
     * hardcoded.
     */
    boolean isOpenLProject(List<Plugin> buildPlugins, File sourceDirectory) {
        if (sourceDirectory != null && new File(sourceDirectory, ProjectDescriptor.FILE_NAME).isFile()) {
            return true;
        }
        if (buildPlugins == null) {
            return false;
        }
        var pluginGroupId = plugin.getGroupId();
        var pluginArtifactId = plugin.getArtifactId();
        return buildPlugins.stream().anyMatch(p ->
                pluginGroupId.equals(p.getGroupId()) && pluginArtifactId.equals(p.getArtifactId()));
    }

    String getHeader() {
        return getClass().getSimpleName();
    }

    /**
     * Returns a builder of the engine of an OpenL project, which reads the OpenL projects it depends on from the
     * workspace folder when it has any.
     */
    SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<Object> engineFactory(String sourcePath,
                                                                                      boolean hasDependencies,
                                                                                      ClassLoader classLoader,
                                                                                      boolean executionMode,
                                                                                      Map<String, Object> externalParameters) {
        var builder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<Object>();
        if (hasDependencies) {
            builder.setWorkspace(workspaceFolder.getPath());
        }
        return builder.setProject(sourcePath)
                .setClassLoader(classLoader)
                .setExecutionMode(executionMode)
                .setExternalParameters(externalParameters);
    }

    URL[] toURLs(List<String> files) throws MalformedURLException {
        debug("Converting file paths to URLs...");
        var urls = new ArrayList<URL>(files.size());
        for (String file : files) {
            debug("   > ", file);
            urls.add(new File(file).toURI().toURL());
        }
        return urls.toArray(new URL[0]);
    }

    void info(CharSequence message, Object... args) {
        if (getLog().isInfoEnabled()) {
            getLog().info(getMessage(message, args));
        }
    }

    void warn(CharSequence message, Object... args) {
        if (getLog().isWarnEnabled()) {
            getLog().warn(getMessage(message, args));
        }
    }

    void error(CharSequence message, Object... args) {
        if (getLog().isErrorEnabled()) {
            getLog().error(getMessage(message, args));
        }
    }

    void error(Exception ex) {
        if (getLog().isErrorEnabled()) {
            getLog().error(ex);
        }
    }

    void debug(CharSequence message, Object... args) {
        if (getLog().isDebugEnabled()) {
            getLog().debug(getMessage(message, args));
        }
    }

    void debug(Exception ex) {
        if (getLog().isDebugEnabled()) {
            getLog().debug(ex);
        }
    }

    private CharSequence getMessage(CharSequence message, Object[] args) {
        if (CollectionUtils.isEmpty(args)) {
            return message;
        }
        var sb = new StringBuilder(message);
        for (Object obj : args) {
            sb.append(obj);
        }
        return sb;
    }

    protected Set<Artifact> getDependentOpenLProjects() {
        return splitArtifacts().get(true);
    }

    protected Set<Artifact> getDependentNonOpenLProjects() {
        return splitArtifacts().get(false);
    }

    /**
     * Returns the artifacts of the project split into OpenL projects ({@code true}) and the others ({@code false}).
     * Each archive is opened once for an execution of a goal.
     */
    private Map<Boolean, Set<Artifact>> splitArtifacts() {
        if (splitArtifacts == null) {
            var openL = new HashSet<Artifact>();
            var nonOpenL = new HashSet<Artifact>();
            for (Artifact artifact : project.getArtifacts()) {
                if (ZipUtils.contains(artifact.getFile(), OPENL_FILES::contains)) {
                    openL.add(artifact);
                    debug("OpenL artifact : ", artifact);
                } else {
                    nonOpenL.add(artifact);
                    debug("Non OpenL artifact : ", artifact);
                }
            }
            splitArtifacts = Map.of(true, Collections.unmodifiableSet(openL), false,
                    Collections.unmodifiableSet(nonOpenL));
        }
        return splitArtifacts;
    }

    static boolean skipOpenLCoreDependency(List<String> dependencyTrail) {
        for (var i = 1; i < dependencyTrail.size() - 1; i++) {
            var dependency = dependencyTrail.get(i);
            if (dependency.startsWith("org.openl.rules:") || dependency.startsWith("org.openl:") || dependency
                    .startsWith("org.slf4j:")) {
                return true;
            }
        }
        return false;
    }

    static boolean isOpenLCoreDependency(String group) {
        return "org.openl.rules".equals(group) || "org.openl".equals(group) || "org.slf4j".equals(group);
    }

    static boolean isRuntimeScope(String scope) {
        return Artifact.SCOPE_RUNTIME.equals(scope) || Artifact.SCOPE_COMPILE.equals(scope);
    }

    /**
     * Returns the set of non-OpenL artifacts that the project declares (directly or transitively
     * through a declared dependency) and whose scope is accepted by {@code scopeFilter}. Mirrors the
     * filter used by {@code openl:package} (runtime/compile) and {@code openl:verify} (provided):
     * <ol>
     *     <li>artifact's scope must satisfy {@code scopeFilter} and must not be an OpenL-core
     *         dependency;</li>
     *     <li>artifact's dependency trail must contain at least the project entry plus one declared
     *         entry, and must not pass through an OpenL/SLF4j dependency;</li>
     *     <li>the {@code groupId:artifactId} key derived from the trail's second entry must be in
     *         the set of POM-declared dependencies that also satisfy {@code scopeFilter}.</li>
     * </ol>
     */
    protected Set<Artifact> getFilteredDependencies(Predicate<String> scopeFilter) {
        var allowed = getAllowedDependencies(scopeFilter);
        var dependencies = new HashSet<Artifact>();
        for (Artifact artifact : getDependentNonOpenLProjects()) {
            if (isSkipped(artifact, scopeFilter)) {
                continue;
            }
            var tr = artifact.getDependencyTrail().get(1);
            var key = tr.substring(0, tr.indexOf(':', tr.indexOf(':') + 1));
            if (allowed.contains(key)) {
                debug("ADD : ", artifact);
                dependencies.add(artifact);
            }
        }
        return dependencies;
    }

    /**
     * Checks whether the artifact is left out of the filtered dependencies, and tells why in the debug log: by its
     * scope or its OpenL-core group, by its dependency depth, or as a transitive dependency of an OpenL or SLF4j one.
     */
    private boolean isSkipped(Artifact artifact, Predicate<String> scopeFilter) {
        if (!scopeFilter.test(artifact.getScope()) || isOpenLCoreDependency(artifact.getGroupId())) {
            debug(SKIP_PREFIX, artifact);
            return true;
        }
        List<String> dependencyTrail = artifact.getDependencyTrail();
        if (dependencyTrail.size() < 2) {
            debug(SKIP_PREFIX, artifact, " (by dependency depth)");
            return true;
        }
        if (skipOpenLCoreDependency(dependencyTrail)) {
            debug(SKIP_PREFIX, artifact, " (transitive dependency from OpenL or SLF4j dependencies)");
            return true;
        }
        return false;
    }

    /**
     * Returns the {@code groupId:artifactId} versionless keys of every POM-declared dependency whose
     * scope is accepted by {@code scopeFilter} and that is not an OpenL-core dependency. Used as the
     * "allowed" set in {@link #getFilteredDependencies(Predicate)}.
     */
    protected Set<String> getAllowedDependencies(Predicate<String> scopeFilter) {
        var allowed = new HashSet<String>();
        for (Dependency dep : project.getDependencies()) {
            // Maven's effective model preserves the raw POM scope; the documented "compile" default
            // is applied later by the artifact resolver, not the model — normalize here.
            var scope = dep.getScope() == null ? Artifact.SCOPE_COMPILE : dep.getScope();
            if (!scopeFilter.test(scope) || isOpenLCoreDependency(dep.getGroupId())) {
                debug(SKIP_PREFIX, dep);
                continue;
            }
            allowed.add(ArtifactUtils.versionlessKey(dep.getGroupId(), dep.getArtifactId()));
        }
        return allowed;
    }

}
