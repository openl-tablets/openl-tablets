package org.openl.rules.ui;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import org.openl.engine.OpenLSystemProperties;
import org.openl.rules.common.ProjectException;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.instantiation.ReloadType;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.project.resolving.InvalidProjectDescriptorException;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.project.resolving.ProjectResolvingException;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.serialization.ProjectJacksonObjectMapperFactoryBean;
import org.openl.rules.testmethod.TestSuiteExecutor;
import org.openl.rules.webstudio.dependencies.DownloadedProjects;
import org.openl.rules.webstudio.dependencies.MavenDependencyResolver;
import org.openl.rules.webstudio.dependencies.ProjectPom;
import org.openl.rules.webstudio.dependencies.ProjectPoms;
import org.openl.rules.webstudio.dependencies.WebStudioWorkspaceDependencyManagerFactory;
import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.admin.AdministrationSettings;
import org.openl.rules.webstudio.web.repository.ProjectDescriptorArtefactResolver;
import org.openl.rules.webstudio.web.servlet.RulesUserSession;
import org.openl.rules.webstudio.web.util.ProjectArtifactUtils;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.dtr.DesignTimeRepositoryListener;
import org.openl.rules.workspace.dtr.impl.FileMappingData;
import org.openl.rules.workspace.lw.LocalWorkspace;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.service.history.ProjectHistoryService;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

/**
 * @author snshor
 */
// Kept as an open refactoring task: it needs a design change beyond this cleanup.
@SuppressWarnings("java:S1135")
// TODO Separate user session from app session
@Slf4j
public class WebStudio implements DesignTimeRepositoryListener {


    private static final Comparator<Module> MODULES_COMPARATOR = Comparator.comparing(Module::getName,
            String.CASE_INSENSITIVE_ORDER);
    private static final Comparator<ProjectDescriptor> PROJECT_DESCRIPTOR_COMPARATOR = Comparator
            .comparing(ProjectDescriptor::getName, String.CASE_INSENSITIVE_ORDER);

    @Getter
    private final ProjectModel model;
    @Getter
    private final ProjectResolver projectResolver;
    /**
     * Guards {@link #projects}: the projects of the session are read, built and dropped under it alone.
     *
     * <p>Never the monitor of the studio. A model building its dependency manager reads the projects while it holds
     * its own monitor, and a request opening a module holds the studio's monitor while it waits for the model's: a
     * read waiting for the studio would leave both waiting for good.
     */
    private final Object projectsLock = new Object();
    private @Nullable Map<String, List<ProjectDescriptor>> projects;

    /** Written under the monitor of the studio, and read without it by requests that do not wait for it. */
    @Getter
    private volatile String currentRepositoryId;
    // Each is replaced whole, never changed through these fields, so the volatile reference alone publishes it.
    @SuppressWarnings("java:S3077")
    private volatile ProjectDescriptor currentProject;
    @Getter
    @SuppressWarnings("java:S3077")
    private volatile Module currentModule;

    private boolean forcedCompile = true;
    private boolean manualCompile;
    /**
     * The module whose workbook a write has changed, waiting to be built from it again.
     *
     * <p>Named rather than flagged: a request to compile says nothing about which module it is for, and the
     * session moves between modules and projects. What is dropped is what was compiled from this module and from
     * every module using it, whichever module is opened next. Building the one that happens to be open next instead
     * would rebuild a module nobody wrote to and leave the written one answering from the workbook it used to have.
     */
    private final AtomicReference<Module> rewrittenModule = new AtomicReference<>();
    /**
     * The module whose workbook a write has changed while compiling is the reader's to ask for, waiting for
     * them to ask.
     *
     * <p>Named for the same reason the rewritten one is: the reader may read other modules before they come
     * back to this one, and opening another module must neither take the request away nor spend it on a module
     * nobody wrote to.
     */
    private final AtomicReference<Module> moduleToVerify = new AtomicReference<>();
    /** The compilation the screens were last told a write left waiting. */
    private final AtomicReference<RegisteredCompilation> announcedWrite = new AtomicReference<>();
    @Getter
    private final Map<String, Object> externalProperties;

    private final RulesUserSession rulesUserSession;

    private final RepositoryAclService designRepositoryAclService;

    private final Authentication authentication;
    private final ProjectDescriptorArtefactResolver pdArtefactResolver;

    @Getter
    private final ApplicationEventPublisher eventPublisher;
    /** Downloads the dependencies a rules.xml names by Maven coordinates. */
    @Getter
    private final @Nullable MavenDependencyResolver mavenDependencyResolver;

    /** Lets one write at a time into the workbooks this session holds. */
    @Getter
    private final WorkbookWrites workbookWrites = new WorkbookWrites();
    /** Lets the requests of this session work with one project at a time. */
    private final ProjectTurns projectTurns = new ProjectTurns(ProjectTurns.DEFAULT_PATIENCE);
    /** The projects downloaded from the Maven repository the session opened. */
    private final DownloadedProjects downloadedProjects = new DownloadedProjects();

    public WebStudio(RulesUserSession rulesUserSession,
                     TestSuiteExecutor testSuiteExecutor,
                     RepositoryAclService designRepositoryAclService,
                     ProjectDescriptorArtefactResolver projectDescriptorArtefactResolver,
                     ApplicationEventPublisher eventPublisher,
                     @Nullable MavenDependencyResolver mavenDependencyResolver) {
        model = new ProjectModel(this, testSuiteExecutor);
        this.designRepositoryAclService = designRepositoryAclService;
        this.pdArtefactResolver = projectDescriptorArtefactResolver;
        this.rulesUserSession = rulesUserSession;
        this.eventPublisher = eventPublisher;
        this.mavenDependencyResolver = mavenDependencyResolver;
        authentication = SecurityContextHolder.getContext().getAuthentication();
        initWorkspace(rulesUserSession.getUserWorkspace());
        projectResolver = ProjectResolver.getInstance();
        externalProperties = new HashMap<>();
        copyExternalProperty(OpenLSystemProperties.DISPATCHING_VALIDATION);
    }

    private void copyExternalProperty(String key) {
        String value = Props.text(key);
        externalProperties.put(key, value);
    }

    private void initWorkspace(UserWorkspace userWorkspace) {
        if (userWorkspace == null) {
            return;
        }

        userWorkspace.getDesignTimeRepository().addListener(this);
    }

    public @Nullable String getLogicalName(RulesProject project) {
        return project == null ? null : pdArtefactResolver.getLogicalName(project);
    }

    public void saveProject(RulesProject project) throws ProjectException {
        if (project.isInPlace()) {
            // Every edit is in the folder of the design repository already: there is nothing to write, no folder to
            // rename, and the history of the edits is kept to roll them back.
            project.save();
            return;
        }
        try {
            var projectName = project.getName();
            var logicalName = getLogicalName(project);
            var userWorkspace = rulesUserSession.getUserWorkspace();
            var renameProject = !logicalName.equals(project.getName());
            if (renameProject) {
                prepareRename(project, logicalName, userWorkspace);
            }
            ProjectHistoryService.deleteHistory(userWorkspace, projectName);
            project.save();
            var repository = project.getDesignRepository();
            if (renameProject && isBaseBranch(repository) && repository.supports().mappedFolders()) {
                var localWorkspace = rulesUserSession.getUserWorkspace().getLocalWorkspace();
                var repoRoot = localWorkspace.getRepository(project.getRepository().getId()).getRoot().toFile();
                var prevPath = project.getFolderPath();
                var index = prevPath.lastIndexOf('/');
                var newPath = prevPath.substring(0, index + 1) + logicalName;
                var source = folderInside(repoRoot, prevPath);
                var target = folderInside(repoRoot, newPath);
                var renamed = source != null && target != null && source.renameTo(target);
                if (!renamed) {
                    log.warn("Cannot rename folder from {} to {}", prevPath, newPath);
                }
            }
            userWorkspace.refresh();
            if (model.isModified()) {
                // Project sources were modified while saving, probably conflicts resolved automatically
                // Require modules reload and recompilation
                resetProjects();
            }
        } catch (IOException e) {
            throw new ProjectException(e.getMessage(), e);
        }
    }

    /**
     * Prepares the project, whose logical name differs from its name, to be saved.
     *
     * <p>A repository without mapped folders keeps the name of the project in rules.xml. A repository with mapped
     * folders maps the project to the folder named after its logical name.
     */
    private void prepareRename(RulesProject project,
                               String logicalName,
                               UserWorkspace userWorkspace) throws ProjectException, IOException {
        if (!project.getDesignRepository().supports().mappedFolders()) {
            inTurn(project.getProjectId(), getModel()::clearModuleInfo);

            // Revert project name in rules.xml
            var artefact = (AProjectResource) project
                    .getArtefact(ProjectDescriptor.FILE_NAME);
            ProjectDescriptor projectDescriptor;
            try (var content = artefact.getContent()) {
                projectDescriptor = ProjectDescriptor.read(content);
            }
            projectDescriptor.setName(project.getName());
            if (!designRepositoryAclService.isGranted(artefact, List.of(BasePermission.WRITE))) {
                throw new Message("There is no permission for modifying '%s' file.".formatted(
                        ProjectArtifactUtils.extractResourceName(artefact)));
            }
            artefact.setContent(new ByteArrayInputStream(projectDescriptor.toBytes()));
            resetProjects();
        } else {
            var mappingData = project.getFileData().getAdditionalData(FileMappingData.class);
            if (mappingData != null) {
                mappingData
                        .setExternalPath(userWorkspace.getDesignTimeRepository().getRulesLocation() + logicalName);
            }
        }
    }

    /**
     * Tells whether the repository works on its base branch. Projects are renamed only on the base branch.
     */
    private static boolean isBaseBranch(Repository repository) {
        if (repository.supports().branches()) {
            var branchRepository = (BranchRepository) repository;
            return branchRepository.getBranch().equals(branchRepository.getBaseBranch());
        }
        return true;
    }

    /**
     * The workspace of the user this studio belongs to.
     *
     * <p>Reachable from any thread: the studio holds the user's session, so work carried out for it — a module
     * compiled in the background, say — needs no HTTP request of its own to find the workspace.
     */
    public UserWorkspace getUserWorkspace() {
        return rulesUserSession.getUserWorkspace();
    }

    public @Nullable RulesProject getCurrentProject() {
        // Read once: a reset of the studio may drop the project meanwhile.
        var project = currentProject;
        return project == null ? null : projectOf(currentRepositoryId, project);
    }

    /**
     * The project of the workspace the descriptor was resolved for, in the given repository.
     *
     * <p>A workspace copy is opened into a folder named after the project; a project edited in place keeps its own
     * folder, and is mostly found by the name its descriptor declares.
     *
     * <p>A project found by a name is taken only when the folder of the descriptor is its folder: in a repository of
     * nested folders, the folder name of one project may be the name of another.
     */
    public @Nullable RulesProject projectOf(String repositoryId, ProjectDescriptor descriptor) {
        var folder = descriptor.getProjectFolder();
        return Stream.of(folder.getFileName().toString(), descriptor.getName())
                .map(name -> getProject(repositoryId, name))
                .filter(project -> project != null && isFolderOf(project, folder))
                .findFirst()
                .orElse(null);
    }

    /**
     * The {@code pom.xml} of the project, whose dependencies a compilation of it takes into account: the one its folder
     * holds, with the changes not saved yet. A project of the workspace reads the POMs it names by a relative path,
     * such as a parent of a build of several modules, from its design repository; another one, from its folder. A
     * project without one below an anchor has the one the OpenL Maven Plugin builds it with ({@link ProjectPoms}).
     *
     * @return the {@code pom.xml}, or {@code null} when the project has none, when no Maven repository is set, or when
     *         it is downloaded from the Maven repository and carries its libraries
     */
    public @Nullable ProjectPom pomOf(ProjectDescriptor descriptor) {
        var folder = descriptor.getProjectFolder();
        var resolver = mavenDependencyResolver;
        if (folder == null || resolver == null || !resolver.isEnabled() || resolver.isDownloaded(folder)) {
            return null;
        }
        try {
            var project = projectOf(descriptor);
            return project == null
                    ? ProjectPoms.inFolder(folder, folder)
                    : ProjectPoms.inRepository(project, folder, descriptor.getDependencies());
        } catch (IOException e) {
            log.warn("Cannot read the pom.xml of the project '{}'.", descriptor.getName(), e);
            return null;
        }
    }

    /**
     * The project of the workspace the descriptor was resolved for, in whichever repository: the descriptor a
     * compilation holds may be another reading of the project, so it is matched by its name and its folder.
     */
    private @Nullable RulesProject projectOf(ProjectDescriptor descriptor) {
        return getProjects().keySet()
                .stream()
                .map(repositoryId -> projectOf(repositoryId, descriptor))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /** Whether the folder is that of the project: it ends with the path of the project in its repository. */
    private static boolean isFolderOf(RulesProject project, Path folder) {
        return folder.endsWith(project.getFolderPath());
    }

    /**
     * Resolves the path against the root folder.
     *
     * <p>Returns {@code null} when the path leads outside the root, for example through {@code ..} segments, or
     * names the root itself.
     */
    static @Nullable File folderInside(File root, String path) throws IOException {
        var folder = new File(root, path).getCanonicalFile();
        return folder.getPath().startsWith(root.getCanonicalPath() + File.separator) ? folder : null;
    }

    public @Nullable RulesDeploy getCurrentProjectRulesDeploy() {
        try {
            var project = getCurrentProject();
            if (project != null && project.hasArtefact(RulesDeploy.FILE_NAME)) {
                return readRulesDeploy(project);
            }
            return null;
        } catch (IOException e) {
            if (StringUtils.isNotBlank(e.getMessage())) {
                throw new Message("Invalid Rules Deploy Configuration: " + e.getMessage());
            }
            throw new Message("Invalid Rules Deploy Configuration.");
        }
    }

    /**
     * Reads the deploy configuration of the project.
     *
     * @return the configuration, or {@code null} when the project has none
     */
    private static @Nullable RulesDeploy readRulesDeploy(RulesProject project) throws IOException {
        try {
            var artefact = project.getArtefact(RulesDeploy.FILE_NAME);
            if (artefact instanceof AProjectResource resource) {
                try (var content = resource.getContent()) {
                    return RulesDeploy.read(content);
                }
            }
        } catch (ProjectException ignore) {
            // The artefact has gone since it was checked, so the project has no deploy configuration.
        }
        return null;
    }

    public ProjectJacksonObjectMapperFactoryBean getCurrentProjectJacksonObjectMapperFactoryBean() {
        var compiledOpenClass = getModel().getCompiledOpenClass();
        var objectMapperFactory = new ProjectJacksonObjectMapperFactoryBean();
        objectMapperFactory.setRulesDeploy(getCurrentProjectRulesDeploy());
        objectMapperFactory.setXlsModuleOpenClass((XlsModuleOpenClass) compiledOpenClass
                .getOpenClassWithErrors());
        var classLoader = compiledOpenClass.getClassLoader();
        objectMapperFactory.setClassLoader(classLoader);
        return objectMapperFactory;
    }

    public @Nullable RulesProject getProject(String repositoryId, String name) {
        if (downloadedProjects.holds(repositoryId)) {
            return downloadedProjects.project(repositoryId, name);
        }
        var userWorkspace = rulesUserSession.getUserWorkspace();
        try {
            return userWorkspace.getProject(repositoryId, name, false);
        } catch (ProjectException e) {
            return null;
        }
    }

    public ProjectDescriptor getCurrentProjectDescriptor() {
        return currentProject;
    }

    public List<ProjectDescriptor> getAllProjects() {
        return sortedByName(getProjects());
    }

    /** The projects of every repository in one list, by name. */
    private static List<ProjectDescriptor> sortedByName(Map<String, List<ProjectDescriptor>> projects) {
        var allProjects = new ArrayList<ProjectDescriptor>();
        projects.values().forEach(allProjects::addAll);
        allProjects.sort(PROJECT_DESCRIPTOR_COMPARATOR);
        return allProjects;
    }

    /**
     * The projects of the session's workspace by the repository they come from, resolved once and kept until the
     * workspace changes.
     *
     * <p>Answered without the studio's monitor, so a model compiling a project may ask for them whatever request of
     * the session holds the studio.
     */
    @Synchronized("projectsLock")
    public Map<String, List<ProjectDescriptor>> getProjects() {
        if (projects == null) {
            var resolved = new HashMap<String, List<ProjectDescriptor>>();
            try {
                var localWorkspace = rulesUserSession.getUserWorkspace().getLocalWorkspace();
                for (AProject project : localWorkspace.getProjects()) {
                    addProjectDescriptor(resolved, localWorkspace, project);
                }
            } catch (Exception e) {
                log.error(e.getMessage(), e);
                return Collections.emptyMap();
            }
            projects = resolved;
        }
        return projects;
    }

    /** Drops the projects resolved so far: they are resolved afresh the next time they are asked for. */
    @Synchronized("projectsLock")
    private void dropProjects() {
        projects = null;
    }

    /**
     * Resolves the descriptor of the project and adds it to the projects of its repository. A project that cannot be
     * resolved is logged and left out.
     *
     * <p>A project whose descriptor is missing or not valid, such as one deleted or still being copied by another
     * program, is logged in one line that names the file and the reason. Any other failure is logged with its stack
     * trace.
     */
    private void addProjectDescriptor(Map<String, List<ProjectDescriptor>> resolved,
                                      LocalWorkspace localWorkspace,
                                      AProject project) {
        try {
            var repoId = project.getRepository().getId();
            List<ProjectDescriptor> projectDescriptors = resolved.computeIfAbsent(repoId, k -> new ArrayList<>());
            // A project edited in place is in a folder of the design repository, the others are in the workspace.
            var repository = project.getRepository() instanceof LocalRepository own
                    ? own
                    : localWorkspace.getRepository(project.getRepository().getId());
            var folder = repository.getRoot().resolve(project.getFolderPath());
            // A project edited in place holds the files its repository ignores, such as the output of a build.
            var resolvedDescriptor = projectResolver.resolve(folder, repository::ignores);
            if (resolvedDescriptor != null) {
                resolvedDescriptor.getModules().sort(MODULES_COMPARATOR);
                projectDescriptors.add(resolvedDescriptor);
            }
        } catch (InvalidProjectDescriptorException e) {
            log.warn("Project '{}' is skipped. {}", project.getName(), e.getMessage());
        } catch (Exception e) {
            log.warn(e.getMessage(), e);
        }
    }

    /**
     * Asks for the module that is open to be built from its workbook again, and for nothing besides it.
     *
     * <p>The next time any module is opened, what was compiled from this one is dropped and built afresh, and so
     * is every module using it: the module opened may be one of them. Every other module the session has compiled
     * stays as it is, and so does the compilation the screen is following until then.
     *
     * <p>Asked for whatever the automatic-compilation setting says: the caller has left the workbook the
     * session holds in a state that answers for nothing, and it has to be read again before anything else is.
     */
    public synchronized void rebuildCurrentModule() {
        rewrittenModule.set(getCurrentModule());
        // What the session holds about the module was worked out from the workbook as it was before the write:
        // the compilation it followed, the results of the tests it ran, the trace it kept. None of that answers
        // for the module any more, so it is dropped — and the status says the module is waiting to be compiled
        // rather than reporting what the workbook used to say.
        publishWorkspaceReset(true);
    }

    /**
     * Says that a write changed the workbook of the module that is open.
     *
     * <p>With automatic compilation on, the module is built from the changed workbook again straight away.
     * With it off, it is not: on a project of any size compiling after every edit is the wait that setting
     * exists to avoid, so the module is left waiting and the reader asks for it with Verify when they are
     * ready. Until then the tables read as they are written — it is the same workbook — and what the compiler
     * said about them is what it said before the write.
     *
     * <p>Every screen following the project is told that it waits, not only the one that wrote: another screen
     * would read the tables as they were compiled before the write. They are told once for each compilation: a later
     * write leaves the project waiting as the first one did.
     */
    public synchronized void recompileCurrentModule() {
        if (isAutoCompile()) {
            rebuildCurrentModule();
            return;
        }
        moduleToVerify.set(getCurrentModule());
        publishWorkspaceReset(true);
        var compilation = model.getCurrentCompilation();
        if (announcedWrite.getAndSet(compilation) != compilation) {
            model.publishStatusChanged();
        }
    }

    /**
     * Whether a write changed a module the session has not built from the changed workbook yet.
     *
     * <p>What it compiled before the write was worked out from the workbook as it stood then, so it answers for
     * nothing now: a screen asking how the project stands is told the module is waiting to be compiled rather
     * than what the workbook used to say.
     *
     * <p>Answered without taking the session's lock: the status is asked for while the session may be opening a
     * project, and a reader of one field has no business waiting behind that.
     */
    public boolean isAwaitingRecompile() {
        return rewrittenModule.get() != null;
    }

    /**
     * Tells the session's caches that what they hold was worked out from a workbook that has since changed.
     *
     * @param currentProjectOnly whether only the project open changed, rather than any project of the session
     */
    private void publishWorkspaceReset(boolean currentProjectOnly) {
        if (eventPublisher == null) {
            return;
        }
        try {
            var project = currentProjectOnly ? getCurrentProject() : null;
            eventPublisher.publishEvent(new WorkspaceResetEvent(this, project == null ? null : project.getProjectId()));
        } catch (RuntimeException e) {
            log.warn("Failed to publish workspace reset event", e);
        }
    }

    public synchronized void resetProjects() {
        doResetProjects();
    }

    private void doResetProjects() {
        forcedCompile = true;
        try {
            rulesUserSession.getUserWorkspace().syncProjects();
            rulesUserSession.getUserWorkspace().refresh();
        } finally {
            // Dropped once the workspace is read again: a compilation reads the projects without waiting for the
            // studio, and what it resolved while the workspace was being refreshed would be kept otherwise.
            dropProjects();
        }
        // Remembers when the sources were changed last, so that only a change made from now on counts
        model.isModified();
    }

    /**
     * Reads the projects of the session again after a change of the project, and lets go of the one open.
     *
     * <p>It waits only for the requests at work with another project. An execution of the changed project does not hold
     * the reset up: the reset stops it.
     */
    public void reset(ProjectId changed) {
        projectTurns.during(changed, this::resetInTurn);
    }

    private synchronized void resetInTurn() {
        doResetProjects();
        currentModule = null;
        currentProject = null;
        // Signal session-scoped caches (compile status, test/run/trace results) to drop
        // stale entries derived from the now-invalidated workspace state. A subscriber
        // failure must never break reset(): several critical flows (e.g. merge-conflict
        // resolution) rely on reset() completing so the workspace is left consistent.
        publishWorkspaceReset(false);
    }

    private void reset(ReloadType reloadType) {
        try {
            model.reset(reloadType, currentModule);
        } catch (Exception e) {
            log.error("Error when trying to reset studio model", e);
        }
    }

    public boolean isAutoCompile() {
        return Props.bool(AdministrationSettings.AUTO_COMPILE);
    }

    public void invokeManualCompile() {
        manualCompile = true;
    }

    /**
     * Has the current request work with the project until it is answered. The requests at work with another project
     * end first, and the project is read again then: it may have changed, or gone to another branch, meanwhile.
     *
     * <p>Operations of a bean ask for it with {@code @InProjectTurn}, before they open or change the project and
     * before {@link #getWorkbookWrites() the workbook writes}.
     *
     * @return the project as it is now
     * @see ProjectTurns
     */
    public RulesProject takeTurn(RulesProject project) {
        projectTurns.take(project.getProjectId());
        return getUserWorkspace().getProjectById(project.getProjectId(), false).orElse(project);
    }

    /**
     * Runs work on the project once the requests at work with another project have ended. Another project can be opened
     * as soon as the work is done, unless the current request keeps this one.
     */
    public <E extends Exception> void inTurn(ProjectId project, ProjectTurns.Action<E> work) throws E {
        projectTurns.during(project, work);
    }

    /** Runs work on the project on the executor, as {@link #inTurn} does, and returns at once. */
    public void launchInTurn(ProjectId project, String name, Executor executor, Runnable work) {
        projectTurns.launch(project, name, executor, work);
    }

    /** Drops the launched work of the name that has not begun yet. */
    public void cancelLaunched(ProjectId project, String name) {
        projectTurns.cancelLaunched(project, name);
    }

    /**
     * Waits for the project of the current request to be compiled. A request for another project does not wait long
     * for the compilation: this request is refused then. A request that writes is never refused so, as it may have
     * written already.
     *
     * @throws ConflictException when another project was opened meanwhile
     */
    public void awaitInTurn(Runnable compiled) {
        if (workbookWrites.isWriting()) {
            compiled.run();
        } else {
            projectTurns.await(compiled);
        }
    }

    /**
     * Keeps the project of the current request open while an execution of its rules runs in the background. A request
     * for another project does not wait long for the execution: it is stopped then.
     *
     * @param execution the execution the current request started
     * @param stop      stops the execution
     */
    public void keepTurnWhile(CompletableFuture<?> execution, Runnable stop) {
        projectTurns.keepWhile(execution, stop);
    }

    public synchronized void init(String repositoryId, @Nullable String branchName, String projectName, String moduleName) {
        try {
            log.debug("Repository id='{}' Branch='{}'  Project='{}'  Module='{}'",
                    repositoryId,
                    branchName,
                    projectName,
                    moduleName);
            // Two repositories may each hold a project of the same name, with a module of the same name in it,
            // and they are two modules: what tells them apart is the repository they were read from.
            var anotherRepositoryOpened = !Objects.equals(currentRepositoryId, repositoryId);
            currentRepositoryId = repositoryId;
            var project = getProjectByName(currentRepositoryId, projectName);
            checkFound(projectName, project);
            // switch current project branch to the selected
            if (branchName != null && project != null) {
                var newProjectName = setProjectBranch(project, branchName);
                if (newProjectName != null) {
                    projectName = newProjectName;
                }

                // reload project descriptor. Because it might be changed
                project = getProjectByName(currentRepositoryId, projectName);
                checkFound(projectName, project);
            }
            var module = getModule(project, moduleName);
            checkFound(moduleName, module);
            // The descriptors are resolved again whenever the workspace is refreshed, so the same module
            // arrives as a new object; what it names is what tells it from another module.
            var anotherModuleOpened = !ProjectModel.isSameModule(currentModule, module);
            // The module a write changed is built from its workbook again the next time any module is opened: the
            // module asked for may use it, and would otherwise be answered with what was compiled before the write.
            var rewritten = rewrittenModule.get();
            // The reader asked for the module a write left them to compile. Asked for by name: Verify on
            // another module compiles that one and leaves this request standing.
            var verifying = manualCompile && ProjectModel.isSameModule(moduleToVerify.get(), module);
            var anotherProjectOpened = anotherRepositoryOpened || !isProjectOpened(project);
            currentModule = module;
            currentProject = project;
            if (module != null
                    && (verifying || forcedCompile || rewritten != null || anotherModuleOpened || anotherProjectOpened)) {
                openModule(module, verifying, rewritten, anotherProjectOpened, anotherModuleOpened);
            }
        } catch (Exception e) {
            log.error("Failed initialization. Project='{}'  Module='{}'", projectName, moduleName, e);
            handleProjectNotFound();
        }
    }

    /**
     * Fails when a not empty name is requested, but nothing is found by it.
     */
    private void checkFound(@Nullable String name, @Nullable Object found) {
        if (StringUtils.isNotBlank(name) && found == null) {
            handleProjectNotFound();
        }
    }

    /**
     * Whether the model holds the project: of the same name, in the same folder. A new download of a project from the
     * Maven repository, as a snapshot gets, bears the name in another folder, and is another project to compile.
     */
    boolean isProjectOpened(@Nullable ProjectDescriptor project) {
        // Read once: the model may let go of its module meanwhile.
        var module = model.getModuleInfo();
        var opened = module == null ? null : module.getProject();
        return opened != null && project != null
                && WebStudioWorkspaceDependencyManagerFactory.isSameProject(opened, project);
    }

    /**
     * Whether the model holds the project, on the given branch. It does not wait for a compilation.
     *
     * <p>A project being opened is current before the model lets go of the previous one. It is held only after that.
     */
    public boolean holdsProject(ProjectId project, @Nullable String branch) {
        var descriptor = currentProject;
        var open = getCurrentProject();
        // Another project may become current meanwhile. The answer is then about neither of them.
        return open != null
                && descriptor == currentProject
                && open.getProjectId().equals(project)
                && Objects.equals(open.getBranch(), branch)
                && isProjectOpened(descriptor);
    }

    private void openModule(Module module,
                            boolean verifying,
                            @Nullable Module rewritten,
                            boolean anotherProjectOpened,
                            boolean anotherModuleOpened) throws ProjectResolvingException {
        if (rewritten != null) {
            // Its workbook was written to: what was compiled from it, and from every module using it, is dropped
            // and resolved afresh. Asked for before anything else that would compile a module, because only this
            // drops what was compiled from the workbook as it stood before the write — opening a module again
            // would be answered with it.
            model.dropCompiled(rewritten);
        }
        if (forcedCompile) {
            reset(ReloadType.FORCED);
        } else if (verifying) {
            reset(ReloadType.SINGLE);
        } else if (rewritten != null || anotherProjectOpened) {
            // The project compiled as a whole uses the written module too, so it is compiled again with the module.
            model.setModuleInfo(module, ReloadType.SINGLE);
        } else if (anotherModuleOpened) {
            model.setModuleInfo(module, ReloadType.NO);
        } else {
            model.setModuleInfo(module);
        }
        // Listen to the workbooks of the module that was opened, so that a write to one of them is
        // kept as a revision of the project.
        model.initProjectHistory();
        forcedCompile = false;
        manualCompile = false;
        rewrittenModule.compareAndSet(rewritten, null);
        if (verifying) {
            moduleToVerify.set(null);
        }
    }

    private void handleProjectNotFound() {
        throw new NotFoundException("project.identifier.message");
    }

    /**
     * The module of the project known by that name.
     *
     * <p>A module is matched by the name it is known by, which for a module that declares none in rules.xml is the
     * base name of its path. The descriptor the engine resolved adds the folders of the path to that name when
     * another module has it too, so a module of a name shared by several files is found by the resolved name.
     */
    public @Nullable Module getModule(@Nullable ProjectDescriptor project, @Nullable final String moduleName) {
        if (project == null || moduleName == null) {
            return null;
        }
        return CollectionUtils.findFirst(project.getModules(), module -> moduleName.equals(module.getResolvedName()));
    }

    public ProjectDescriptor getProjectByName(String repositoryId, final String name) {
        if (downloadedProjects.holds(repositoryId)) {
            return downloadedProjects.descriptor(repositoryId, name);
        }
        return CollectionUtils.findFirst(getProjects().get(repositoryId), project -> project.getName().equals(name));
    }

    /**
     * The OpenL project in the workspace's dependency closure that the id names,
     * {@code maven:groupId:artifactId:version}, downloaded and opened read-only in the session.
     *
     * @return the project, or {@code null} when the id names no downloaded project
     * @throws NotFoundException when no Maven repository is set, or the project cannot be downloaded
     * @see DownloadedProjects
     */
    public @Nullable RulesProject downloadedProject(String projectId) {
        return downloadedProjects.open(projectId, getMavenDependencyResolver(), getUserWorkspace());
    }

    public String getCurrentUsername() {
        return rulesUserSession.getUserName();
    }

    public void destroy() {
        projectTurns.cancelLaunched();
        model.destroy();
        rulesUserSession.getUserWorkspace().getDesignTimeRepository().removeListener(this);
    }

    public boolean isSupportsBranches() {
        var project = getCurrentProject();
        return project != null && project.isSupportsBranches();
    }

    private String setProjectBranch(ProjectDescriptor descriptor, String branch) {
        try {
            var project = projectOf(currentRepositoryId, descriptor);
            if (isSupportsBranches() && project != null) {
                var previousBranch = project.getBranch();
                if (!branch.equals(previousBranch)) {
                    getModel().clearModuleInfo();
                    project.releaseMyLock();
                    var workspace = rulesUserSession.getUserWorkspace();
                    workspace.setProjectBranch(project, branch);

                    if (project.getLastHistoryVersion() == null) {
                        // move back to previous branch! Because the project is not present in new branch
                        workspace.setProjectBranch(project, previousBranch);
                        log.warn(
                                "Current project does not exists in '{}' branch! Project branch was switched to the previous one",
                                branch);
                    }
                    if (project.isDeleted()) {
                        project.close();
                    } else {
                        // Update files
                        project.open();
                    }

                    var actualName = rulesUserSession.getUserWorkspace().getActualName(project);

                    doResetProjects();

                    return actualName.equals(descriptor.getName()) ? null : actualName;
                }
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }

        return null;
    }

    /**
     * Runs {@code action} with this session's captured {@link Authentication} bound to
     * the current thread's {@link SecurityContextHolder}. Use this when crossing into a
     * worker thread (compilation callbacks, async events) where Spring Security's
     * thread-local context is otherwise empty.
     */
    public void runAsSessionUser(Runnable action) {
        var oldAuthentication = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(authentication);
            action.run();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(oldAuthentication);
        }
    }

    @Override
    public synchronized void onRepositoryModified() {
        dropProjects();
        runAsSessionUser(() -> {
            if (currentProject != null) {
                var project = getCurrentProject();
                if (project == null || !project.isOpened()) {
                    currentProject = null;
                    currentModule = null;
                    model.clearModuleInfo();
                } else if (project.isInPlace()) {
                    // Another program may have written a file of the project edited in place, added one or taken
                    // one away: the screens following it are told of every change, and the reader refreshes it
                    // when they are ready. A workbook written shows the change before the event about it arrives,
                    // so a change told already cannot be told from a new one. A copy in the workspace is not in the
                    // folder the event is about.
                    model.checkProjectFiles();
                    if (model.isChangedOnDisk()) {
                        model.publishStatusChanged();
                    }
                }
            }
        });
    }
}
