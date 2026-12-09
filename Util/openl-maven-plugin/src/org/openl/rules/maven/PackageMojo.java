package org.openl.rules.maven;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProjectHelper;
import org.codehaus.plexus.util.DirectoryScanner;
import org.jspecify.annotations.Nullable;

import org.openl.info.OpenLVersion;
import org.openl.rules.dataformat.yaml.YamlMapperFactory;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.util.CollectionUtils;
import org.openl.util.ProjectPackager;
import org.openl.util.StringUtils;
import org.openl.util.ZipArchiver;

/**
 * Packages an OpenL Tablets project in a ZIP archive.
 *
 * @author Yury Molchan
 * @since 5.19.1
 */
@Mojo(name = "package", defaultPhase = LifecyclePhase.PACKAGE, threadSafe = true,
        requiresDependencyResolution = ResolutionScope.RUNTIME,
        requiresDependencyCollection = ResolutionScope.RUNTIME)
public final class PackageMojo extends BaseOpenLMojo {

    private static final String DEPLOYMENT_YAML = "deployment.yaml";
    /** Classifier of the auto-attached deployment artifact; consumed by {@code PrepareDeploymentBomMojo}. */
    public static final String DEPLOYMENT_CLASSIFIER = "deployment";
    /** Classifier of the auto-attached archive with the tests; skipped by {@code DeployMojo}. */
    static final String TESTS_CLASSIFIER = "tests";
    /** Folder of the project that holds the test modules, packaged into the {@code tests} artifact. */
    static final String TESTS_FOLDER = "tests";
    /** Pattern of every file of the {@link #TESTS_FOLDER}. */
    private static final String TESTS_FILES = TESTS_FOLDER + "/**";
    /** The POM of a project kept in the folder of its build, at the root of the sources: never packaged. */
    static final String POM_FILE_NAME = "pom.xml";
    /** Classifier of the auto-attached jar with the project's compiled classes, like 'attachClasses' in war packaging. */
    private static final String CLASSES_CLASSIFIER = "classes";

    private static final byte[] EMPTY_PUBLISHERS_RULES_DEPLOY = """
            <rules-deploy>
                <publishers/>
            </rules-deploy>
            """.getBytes(StandardCharsets.UTF_8);

    @Parameter(defaultValue = "${project.packaging}", readonly = true)
    String packaging;

    @Component
    MavenProjectHelper projectHelper;

    /**
     * Directory containing the generated artifact.
     */
    @Parameter(defaultValue = "${project.build.directory}", required = true)
    File outputDirectory;

    @Parameter(defaultValue = "${project.build.finalName}", readonly = true)
    String finalName;

    @Parameter(defaultValue = "${project.build.outputDirectory}", required = true, readonly = true)
    File classesDirectory;

    /**
     * Comma separated list of packaging formats. Supported values: zip, jar.
     */
    @Parameter(defaultValue = "zip")
    String format;

    /**
     * Folder to store dependencies inside the OpenL Tablets project.
     *
     * @deprecated It will be removed without replacement.
     */
    // Customer POMs may still set this plugin parameter; removing it breaks their builds.
    @SuppressWarnings("java:S1133")
    @Deprecated(forRemoval = true, since = "6.1.2")
    @Parameter(defaultValue = "lib/")
    String classpathFolder;

    /**
     * Whether to pack the jar with the project's own compiled Java classes (generated datatype beans, the service
     * interface, etc.) into the produced archive under the {@link #classpathFolder}.
     * <p>
     * When the parameter is not set, the decision is automatic. The jar is excluded when the project depends on
     * other OpenL projects and runs the {@code generate} goal. In that case the jar would carry copies of the
     * datatypes that those dependencies (re)generate at runtime in their own classloaders, and the duplicated
     * {@link Class} identities break the engine's interface-to-implementation mapping. In any other case the jar
     * is included, preserving the historical behaviour.
     * <p>
     * {@code true} always includes the jar, even when the automatic decision would exclude it. {@code false}
     * always excludes it: the compiled classes are not placed on the runtime classpath and datatypes are
     * (re)generated at runtime from the rules. The supplemental {@code classes} artifact is attached to the
     * project in any case, so consumers that need the compiled classes for Java code (for example to implement
     * the generated service interface) should depend on it via Maven instead of relying on the in-archive copy.
     *
     * @since 6.1.2
     */
    @Parameter
    @Nullable
    Boolean includeGeneratedClasspathJar;

    /**
     * Classifier that identifies the generated artifact as a supplemental one. By default, if a classifier is not
     * provided, the system creates the artifact as the main one. Maven does not support using multiple main artifacts.
     * Upon the second attempt to create the main artifact without using a classifier, the build fails.
     */
    @Parameter
    String classifier;

    /** Name of the {@link #dependenciesThreshold} parameter; referenced by {@code PomlessConverter}. */
    static final String DEPENDENCIES_THRESHOLD_PARAM = "dependenciesThreshold";

    /**
     * Allowed quantity of dependencies which can be included into the ZIP archive. Usually OpenL Tablets rules require
     * a few dependencies, such as domain models, that is, Java beans, or some utils, for example, JSON parsing.
     * Typically, the quantity of required dependencies does not exceed 3. If transitive dependencies are declared
     * incorrectly, the size of the ZIP package increases dramatically. This parameter allows preventing such situation
     * by failing packaging.
     */
    @Parameter(defaultValue = "3", required = true)
    private int dependenciesThreshold;

    /** Name of the deprecated {@link #deploymentPackage} parameter. */
    static final String DEPLOYMENT_PACKAGE_PARAM = "deploymentPackage";

    /**
     * @deprecated The parameter has no effect and will be removed in a future release. Each dependent OpenL project's
     * {@code rules-deploy.xml} is always replaced with a stub that declares empty {@code <publishers/>}, suppressing
     * publication of the dependency — only the main project is published as a service.
     */
    @Deprecated(forRemoval = true, since = "6.1.0")
    @Parameter
    private Boolean deploymentPackage;

    /** Name of the deprecated {@link #deploymentName} parameter. */
    static final String DEPLOYMENT_NAME_PARAM = "deploymentName";

    /**
     * Names of the deprecated parameters that are still declared but have no effect. A pom can drop them safely;
     * referenced by {@code PomlessConverter}.
     */
    static final Set<String> NO_EFFECT_PARAMS = Set.of(DEPLOYMENT_PACKAGE_PARAM, DEPLOYMENT_NAME_PARAM);

    /**
     * @deprecated The parameter has no effect and will be removed in a future release. The deployment archive and
     * the deployment it declares are always named after the {@code finalName} of the build, the name the
     * {@code deploy} goal looks for.
     */
    @Deprecated(forRemoval = true, since = "7.0.0")
    @Parameter
    @Nullable
    String deploymentName;

    /**
     * Parameter that adds default manifest entries into MANIFEST.MF file.
     *
     * @since 5.23.4
     */
    @Parameter(defaultValue = "true")
    private boolean addDefaultManifest;

    /**
     * Set of key/values to be included to MANIFEST.MF. This parameter overrides default values added by
     * {@linkplain #addDefaultManifest} parameter.
     *
     * @since 5.23.4
     */
    @Parameter
    private Map<String, String> manifestEntries;

    @Parameter(defaultValue = "${user.name}", readonly = true, required = true)
    private String userName;

    /**
     * Sets the list of include patterns to use. All '/' and '\' characters are replaced by
     * <code>File.separatorChar</code>, so the separator used need not match <code>File.separatorChar</code>.
     * <p/>
     * When a pattern ends with a '/' or '\', "**" is appended.
     * <p>
     * If it is not defined, then all files will be included.
     *
     * @since 5.23.6
     */
    @Parameter
    private String[] includes;

    /**
     * Sets the list of exclude patterns to use. All '/' and '\' characters are replaced by
     * <code>File.separatorChar</code>, so the separator used need not match <code>File.separatorChar</code>.
     * <p/>
     * When a pattern ends with a '/' or '\', "**" is appended.
     * <p>
     * If it is not defined, then no files will be excluded.
     * <p>
     * Note: 'pom.xml' file and 'target' directory are excluded always independently on this parameter.
     *
     * @since 5.23.6
     */
    @Parameter
    private String[] excludes = StringUtils.EMPTY_STRING_ARRAY;

    @Parameter(defaultValue = "${basedir}", readonly = true, required = true)
    String projectBaseDir;

    // Builds that still set the deprecated parameter keep working until it is removed.
    @SuppressWarnings("java:S5738")
    @Override
    void execute(String sourcePath, boolean hasDependencies) throws Exception {

        var openLSourceDir = markdown ? markdownCopy() : new File(sourcePath);
        if (CollectionUtils.isEmpty(openLSourceDir.list())) {
            info("No OpenL sources have been found at '", sourcePath, "' path");
            info("Skipping packaging of the empty OpenL project.");
            return;
        }
        var types = getFormats();
        if (CollectionUtils.isEmpty(types)) {
            throw new MojoFailureException("No formats have been defined in the plugin configuration.");
        }
        var dependencyLib = project.getArtifact().getFile();

        var mainArtifactExists = dependencyLib != null && dependencyLib.isFile();
        if (mainArtifactExists && StringUtils.isBlank(classifier) && Arrays.asList(types).contains(packaging)) {
            error("The main artifact have been attached already.");
            error(
                    """
                    You have to use classifier to attach supplemental artifacts \
                    to the project instead of replacing them."""
            );
            throw new MojoFailureException("It is not possible to replace the main artifact.");
        }
        // A deployment archive left by an earlier build must not be taken for the archive of this one.
        Files.deleteIfExists(getOutputFile(outputDirectory, finalName, DEPLOYMENT_CLASSIFIER, types[0]).toPath());
        Set<Artifact> dependencies = getDependencies();
        checkDependenciesThreshold(dependencies);
        final var openLJarPackaging = OpenLPackagings.OPENL_JAR_PACKAGING.equals(packaging);
        if (!mainArtifactExists && CollectionUtils.isNotEmpty(classesDirectory.list()) && !openLJarPackaging) {
            // create a jar file with compiled Java sources for OpenL rules
            var classesJar = getOutputFile(outputDirectory, finalName, CLASSES_CLASSIFIER, OpenLPackagings.JAR_DEPENDENCY_TYPE);
            JarArchiver.archive(classesDirectory, classesJar);

            info("Attaching the classes artifact '", classesJar, "'");
            projectHelper.attachArtifact(project, OpenLPackagings.JAR_DEPENDENCY_TYPE, CLASSES_CLASSIFIER, classesJar);

            if (shouldIncludeGeneratedClasspathJar(hasDependencies)) {
                // the jar goes into the produced archive under the classpath folder
                dependencyLib = classesJar;
            }
        }

        final var includedFiles = scanFiles(openLSourceDir, includes, getExcludes());
        final var descriptor = descriptorWithoutTests(openLSourceDir.toPath());

        for (String type : types) {
            var outputFile = getOutputFile(outputDirectory, finalName, classifier, type);

            writeArchive(outputFile, openLSourceDir, includedFiles, descriptor, dependencyLib, dependencies,
                    openLJarPackaging);

            if (mainArtifactExists || StringUtils.isNotBlank(classifier)) {
                info("Attaching the supplemental artifact '", outputFile, "'");
                projectHelper.attachArtifact(project, type, classifier, outputFile);
            } else {
                info("Registering the main artifact '", outputFile, "'");
                mainArtifactExists = true;
                project.getArtifact().setFile(outputFile);
            }
        }

        buildTestsArtifact(openLSourceDir, types);

        warnIfSet(deploymentPackage, DEPLOYMENT_PACKAGE_PARAM, """
                Dependent OpenL projects always receive a stub 'rules-deploy.xml' with empty publishers \
                to suppress their publication.""");
        warnIfSet(deploymentName, DEPLOYMENT_NAME_PARAM,
                "The deployment archive is always named after 'finalName' of the build.");

        attachDeploymentArtifactForDependents(openLSourceDir, types[0]);
    }

    private void warnIfSet(@Nullable Object deprecatedValue, String name, String reason) {
        if (deprecatedValue != null) {
            warn("Parameter '", name, "' is deprecated and has no effect. ", reason);
        }
    }

    private void checkDependenciesThreshold(Set<Artifact> dependencies) throws MojoFailureException {
        var dependenciesSize = dependencies.size();
        if (dependenciesSize > dependenciesThreshold) {
            error("The quantity of dependencies (",
                    dependenciesSize,
                    ") exceeds the defined threshold in 'dependenciesThreshold=",
                    dependenciesThreshold,
                    "' parameter.");
            for (Artifact artifact : dependencies) {
                error("    : ", artifact);
            }
            throw new MojoFailureException("The quantity of dependencies exceeds the limit");
        }
    }

    // Builds that still set the deprecated parameter keep working until it is removed.
    @SuppressWarnings("java:S5738")
    private void writeArchive(File outputFile,
                              File openLSourceDir,
                              String[] includedFiles,
                              @Nullable ProjectDescriptor descriptor,
                              @Nullable File dependencyLib,
                              Set<Artifact> dependencies,
                              boolean openLJarPackaging) throws IOException {
        final var itselfLink = outputFile.equals(dependencyLib);

        try (var arch = new ZipArchiver(outputFile.toPath())) {
            writeManifest(arch);

            if (openLJarPackaging && CollectionUtils.isNotEmpty(classesDirectory.list())) {
                ProjectPackager.addOpenLProject(classesDirectory, arch);
            }

            var descriptorBytes = descriptor == null ? null : descriptor.toBytes();
            ProjectPackager.addOpenLProject(openLSourceDir, includedFiles, descriptorBytes, arch);

            if (dependencyLib != null && dependencyLib.isFile() && !itselfLink) {
                arch.addFile(dependencyLib, classpathFolder + finalName + ".jar");
            }
            for (Artifact artifact : dependencies) {
                var file = artifact.getFile();
                arch.addFile(file, classpathFolder + file.getName());
            }
        }
    }

    /**
     * Returns {@code rules.xml} of the main archive, the descriptor of the project without the modules of the
     * {@link #TESTS_FOLDER}, whose files go to the {@code tests} artifact instead.
     * <p>
     * A module is left out whatever it is written in: a workbook or a folder of Markdown files. A path pattern of the
     * folder is kept: it finds no file in the archive. When no other module is left, the pattern of every file of the
     * folder takes the place of the modules left out, a module without a path not counted. A descriptor without
     * modules would declare the default ones instead.
     * <p>
     * Returns {@code null} when the descriptor names no module of the folder, or the project has no descriptor:
     * the file is packaged as it is.
     */
    @Nullable
    ProjectDescriptor descriptorWithoutTests(Path projectFolder) {
        var descriptor = ProjectDescriptor.read(projectFolder);
        if (descriptor == null) {
            return null;
        }
        var removed = leaveTestsModulesOut(descriptor);
        if (removed == 0) {
            return null;
        }
        info("The modules of the '", TESTS_FOLDER, "' folder are left out of '", ProjectDescriptor.FILE_NAME,
                "' of the archive: ", removed);
        var kept = new ArrayList<>(descriptor.getModules());
        if (kept.stream().allMatch(module -> StringUtils.isBlank(module.getRulesRootPath()))) {
            var testsFiles = new Module();
            testsFiles.setRulesRootPath(TESTS_FILES);
            kept.add(testsFiles);
            descriptor.setModules(kept);
        }
        return descriptor;
    }

    /**
     * Removes the modules of the {@link #TESTS_FOLDER} from the descriptor and returns how many it removed.
     * <p>
     * A descriptor without such modules is not changed.
     */
    static int leaveTestsModulesOut(ProjectDescriptor descriptor) {
        var projectFolder = descriptor.getProjectFolder();
        var kept = new ArrayList<>(descriptor.getModules());
        if (!kept.removeIf(module -> isInTestsFolder(projectFolder, module))) {
            return 0;
        }
        var removed = descriptor.getModules().size() - kept.size();
        descriptor.setModules(kept);
        return removed;
    }

    /**
     * Checks whether the file of the module lies in the {@link #TESTS_FOLDER} of the project.
     * <p>
     * The folder is the one the archive leaves out: the folder named {@code tests} on disk. Where file names ignore
     * case, a path written {@code Tests/} names it too, and a folder named {@code Tests} on disk is no tests folder.
     * <p>
     * A module without a path, with a path pattern, or with a path the file system cannot hold lies in no folder, nor
     * does a module of the whole project folder, even one named {@code tests}. A module a pattern found is checked by
     * its own path, even when its file name holds {@code *} or {@code ?}.
     */
    private static boolean isInTestsFolder(Path projectFolder, Module module) {
        var folder = firstFolder(projectFolder.toAbsolutePath().normalize(), module);
        return folder != null && TESTS_FOLDER.equals(nameOnDisk(folder));
    }

    /**
     * Returns the first folder of the path of the module, or {@code null} when the path names no file of the project.
     */
    private static @Nullable Path firstFolder(Path root, Module module) {
        var path = module.getRulesRootPath();
        var declaredPattern = module.isModuleWithWildcard() && module.getWildcardRulesRootPath() == null;
        if (path == null || declaredPattern) {
            return null;
        }
        try {
            var file = root.resolve(path).normalize();
            var inProject = file.startsWith(root) && !file.equals(root);
            return inProject ? root.resolve(root.relativize(file).getName(0)) : null;
        } catch (InvalidPathException e) {
            // Such a file cannot exist, so it is in no folder
            return null;
        }
    }

    /** Returns the name of the folder on disk, which differs from the written one where file names ignore case. */
    private static String nameOnDisk(Path folder) {
        try {
            return folder.toRealPath(LinkOption.NOFOLLOW_LINKS).getFileName().toString();
        } catch (IOException e) {
            // A folder that is not on disk keeps the name it is written with
            return folder.getFileName().toString();
        }
    }

    /**
     * Attaches the deployment artifact of an OpenL project that other OpenL projects depend on, unless the project
     * declares empty publishers.
     */
    private void attachDeploymentArtifactForDependents(File openLSourceDir, String artifactType) throws IOException {
        Set<Artifact> openLDependencies = getDependentOpenLProjects();
        if (OpenLPackagings.isOpenL(packaging) && !openLDependencies.isEmpty()) {
            if (OpenLPackagings.hasEmptyPublishers(openLSourceDir.toPath())) {
                info("Project's '", RulesDeploy.FILE_NAME,
                        "' declares empty <publishers/>; skipping the deployment artifact.");
            } else {
                attachDeploymentArtifact(openLDependencies, artifactType);
            }
        }
    }

    private void attachDeploymentArtifact(Set<Artifact> openLDependencies, String artifactType) throws IOException {
        var outputFile = getOutputFile(outputDirectory, finalName, DEPLOYMENT_CLASSIFIER, artifactType);

        var deploymentYamlBytes = YamlMapperFactory.getYamlMapper()
                .writeValueAsBytes(Map.of("name", finalName));

        try (var arch = new ZipArchiver(outputFile.toPath())) {
            // deployment.yaml must be the first entry in the archive
            arch.addFile(deploymentYamlBytes, DEPLOYMENT_YAML);
            var mainArtifact = project.getArtifact();
            arch.addZipEntries(mainArtifact.getFile(), mainArtifact.getArtifactId());

            for (Artifact openLArtifact : openLDependencies) {
                if (!isRuntimeScope(openLArtifact.getScope())) {
                    continue;
                }
                debug("ADD : ", openLArtifact);
                var depArtifactId = openLArtifact.getArtifactId();
                arch.addZipEntries(openLArtifact.getFile(),
                        depArtifactId,
                        name -> !RulesDeploy.FILE_NAME.equals(name));
                arch.addFile(EMPTY_PUBLISHERS_RULES_DEPLOY, depArtifactId + "/" + RulesDeploy.FILE_NAME);
            }
        }

        info("Attaching the deployment artifact '", outputFile, "'");
        projectHelper.attachArtifact(project, artifactType, DEPLOYMENT_CLASSIFIER, outputFile);
    }

    private String[] getFormats() {
        return switch (packaging) {
            case OpenLPackagings.OPENL_PACKAGING -> new String[]{OpenLPackagings.ZIP_DEPENDENCY_TYPE};
            case OpenLPackagings.OPENL_JAR_PACKAGING -> new String[]{OpenLPackagings.JAR_DEPENDENCY_TYPE};
            default -> StringUtils.split(format, ',');
        };
    }

    private Set<Artifact> getDependencies() {
        return getFilteredDependencies(BaseOpenLMojo::isRuntimeScope);
    }

    /**
     * The Markdown copy of the project the {@code compile} goal wrote, packaged instead of the sources.
     *
     * @throws MojoFailureException when the copy is not found: the {@code compile} goal did not run with the same
     *                              setting
     */
    private File markdownCopy() throws MojoFailureException {
        if (!markdownDirectory.isDirectory()) {
            throw new MojoFailureException("""
                    The Markdown copy of the project is not found in '%s'. \
                    The 'compile' goal writes it when 'markdown' is on.""".formatted(markdownDirectory));
        }
        info("Packaging the Markdown copy of the project from '", markdownDirectory, "'");
        return markdownDirectory;
    }

    /**
     * Resolves the {@link #includeGeneratedClasspathJar} parameter. An explicitly configured value always wins.
     * When the parameter is not set, the jar is excluded only for projects that depend on other OpenL projects
     * and pre-generate classes with the {@code generate} goal - the combination that puts copies of the
     * dependencies' datatypes on the deployed runtime classpath.
     * <p>
     * The decision affects only the copy embedded into the produced archive. The supplemental {@code classes}
     * artifact is attached to the project regardless of it.
     */
    boolean shouldIncludeGeneratedClasspathJar(boolean hasOpenLDependencies) {
        if (includeGeneratedClasspathJar != null) {
            return includeGeneratedClasspathJar;
        }
        if (hasOpenLDependencies && isGenerateGoalConfigured()) {
            info("Excluding the generated classes jar from the archive: the project depends on other OpenL ",
                    "projects and pre-generates their datatype classes, which would duplicate the classes ",
                    "regenerated at runtime. Set 'includeGeneratedClasspathJar=true' to force packing the jar.");
            return false;
        }
        return true;
    }

    /** Checks whether any execution of this very plugin in the project's build runs the 'generate' goal. */
    boolean isGenerateGoalConfigured() {
        return project.getBuildPlugins().stream()
                .filter(p -> plugin.getGroupId().equals(p.getGroupId())
                        && plugin.getArtifactId().equals(p.getArtifactId()))
                .flatMap(p -> p.getExecutions().stream())
                .anyMatch(e -> e.getGoals().contains("generate"));
    }

    @Override
    String getHeader() {
        return "OPENL PACKAGING";
    }

    /**
     * Returns the Jar file to generate, based on an optional classifier.
     *
     * @param basedir         the output directory
     * @param resultFinalName the name of the ear file
     * @param classifier      an optional classifier
     * @return the file to generate
     */
    private File getOutputFile(File basedir, String resultFinalName, String classifier, String format) {
        Objects.requireNonNull(basedir, "basedir is not allowed to be null.");
        Objects.requireNonNull(resultFinalName, "finalName is not allowed to be null.");

        var fileName = new StringBuilder(resultFinalName);

        if (StringUtils.isNotBlank(classifier)) {
            fileName.append('-').append(classifier);
        }

        fileName.append('.').append(format);

        return new File(basedir, fileName.toString());
    }

    private Manifest createManifest() {
        var manifest = new Manifest();
        var attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        if (addDefaultManifest) {
            // initialize with default values
            attributes.putValue("Build-Date",
                    ZonedDateTime.now(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            attributes.putValue("Built-By", userName);
            attributes.put(Attributes.Name.IMPLEMENTATION_TITLE,
                    "%s:%s".formatted(project.getGroupId(), project.getArtifactId()));
            attributes.put(Attributes.Name.IMPLEMENTATION_VERSION, project.getVersion());
            if (project.getOrganization() != null) {
                attributes.put(Attributes.Name.IMPLEMENTATION_VENDOR, project.getOrganization().getName());
            }
            attributes.putValue("Created-By", "OpenL Maven Plugin v" + OpenLVersion.getVersion());
        }

        if (manifestEntries != null) {
            for (Map.Entry<String, String> entry : manifestEntries.entrySet()) {
                var key = entry.getKey();
                // if value is empty, create an entry with empty string to prevent nulls in file
                String value = StringUtils.trimToEmpty(entry.getValue());
                attributes.putValue(key, value);
            }
        }
        return manifest;
    }

    private String[] getExcludes() {
        var strings = new ArrayList<String>(excludes.length + 3);
        Collections.addAll(strings, excludes);

        final var targetDir = Path.of(projectBaseDir).relativize(outputDirectory.toPath()) + "/**";
        strings.add(targetDir);
        strings.add(POM_FILE_NAME);
        strings.add(TESTS_FILES);
        return strings.toArray(StringUtils.EMPTY_STRING_ARRAY);
    }

    private static String[] scanFiles(File basedir, @Nullable String[] includes, @Nullable String[] excludes) {
        var scanner = new DirectoryScanner();
        scanner.setBasedir(basedir);
        scanner.setIncludes(includes);
        scanner.setExcludes(excludes);
        scanner.scan();
        return scanner.getIncludedFiles();
    }

    private void writeManifest(ZipArchiver arch) throws IOException {
        if (addDefaultManifest || manifestEntries != null) {
            var manifest = createManifest();
            var baos = new ByteArrayOutputStream();
            manifest.write(baos);
            arch.addFile(baos.toByteArray(), JarFile.MANIFEST_NAME);
        }
    }

    private void buildTestsArtifact(File openLSourceDir, String[] types) throws IOException {
        var testsFiles = scanFiles(openLSourceDir, new String[]{TESTS_FILES}, null);
        if (testsFiles.length == 0) {
            debug("No files found under '", TESTS_FOLDER, "/' folder, skipping tests artifact.");
            return;
        }

        var basePath = openLSourceDir.toPath();
        for (String type : types) {
            var outputFile = getOutputFile(outputDirectory, finalName, TESTS_CLASSIFIER, type);
            try (var arch = new ZipArchiver(outputFile.toPath())) {
                writeManifest(arch);
                for (String file : testsFiles) {
                    arch.addFile(basePath.resolve(file), file);
                }
            }
            info("Attaching the tests artifact '", outputFile, "'");
            projectHelper.attachArtifact(project, type, TESTS_CLASSIFIER, outputFile);
        }
    }

}
