package org.openl.rules.ui;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;

import org.openl.CompiledOpenClass;
import org.openl.OpenClassUtil;
import org.openl.dependency.CompiledDependency;
import org.openl.dependency.ResolvedDependency;
import org.openl.excel.grid.MarkdownFolderModule;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.message.Severity;
import org.openl.rules.lang.xls.OverloadedMethodsDictionary;
import org.openl.rules.lang.xls.XlsHelper;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookListener;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.binding.XlsMetaInfo;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.WrapperLogic;
import org.openl.rules.lang.xls.syntax.TableIds;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.lang.xls.syntax.WorkbookSyntaxNode;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.method.ExecutableRulesMethod;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.dependencies.ProjectExternalDependenciesHelper;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.instantiation.AbstractDependencyManager;
import org.openl.rules.project.instantiation.BusinessProperties;
import org.openl.rules.project.instantiation.IDependencyLoader;
import org.openl.rules.project.instantiation.ReloadType;
import org.openl.rules.project.instantiation.RulesInstantiationException;
import org.openl.rules.project.instantiation.RulesInstantiationStrategy;
import org.openl.rules.project.instantiation.SimpleMultiModuleInstantiationStrategy;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolvingException;
import org.openl.rules.project.validation.openapi.OpenApiProjectValidator;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.rules.table.CompositeGrid;
import org.openl.rules.table.GridTableUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.rules.testmethod.ProjectHelper;
import org.openl.rules.testmethod.TestSuite;
import org.openl.rules.testmethod.TestSuiteExecutor;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.validation.DatatypeUsageCheck;
import org.openl.rules.validation.ValidationUtils;
import org.openl.rules.validation.properties.dimentional.DispatcherTablesBuilder;
import org.openl.rules.webstudio.dependencies.WebStudioWorkspaceDependencyManagerFactory;
import org.openl.rules.webstudio.dependencies.WebStudioWorkspaceRelatedDependencyManager;
import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.SearchScope;
import org.openl.rules.webstudio.web.admin.AdministrationSettings;
import org.openl.rules.workspace.lw.impl.FolderHelper;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.IProjectSourceCodeModule;
import org.openl.studio.projects.service.history.ProjectHistoryService;
import org.openl.studio.projects.service.localization.LocalizationCache;
import org.openl.studio.projects.service.tables.StaleTableIds;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.NullOpenClass;
import org.openl.util.FileTypeHelper;

@Slf4j
public class ProjectModel {


    /**
     * Compiled rules with errors. Representation of wrapper.
     */
    private final AtomicReference<CompiledOpenClass> compiledOpenClass = new AtomicReference<>();
    private final AtomicReference<CompiledOpenClass> openedModuleCompiledOpenClass = new AtomicReference<>();
    /** The threads running rules of the project now. What was compiled is let go of only once none of them uses it. */
    private final Set<Thread> executions = new HashSet<>();
    /** How many releases of what was compiled go on now: no execution starts meanwhile. Guarded by executions. */
    private int releases;
    /**
     * What was compiled when a release let go of what it was compiled with: it is no longer run, though the model may
     * hand it out until it is compiled again. Guarded by executions.
     */
    private final Set<CompiledOpenClass> released = Collections.newSetFromMap(new WeakHashMap<>());
    @Getter
    private volatile boolean compilationInProgress;
    /**
     * Set when the compilation was told to stop, and cleared when one is asked for again.
     *
     * <p>Read by the status, which would otherwise report a compilation that stopped as one still running: what
     * ends it is the absence of further work, not a result.
     */
    @Getter
    private volatile boolean compilationCancelled;
    private final AtomicReference<ResolvedDependency> projectCompilationCompleted = new AtomicReference<>();
    /**
     * The most recent registered compilation cycle. A fresh instance is published whenever the
     * model starts (or has just finished) a compilation — {@link #compileProject(boolean, boolean)},
     * {@link #setModuleInfo(Module, ReloadType)} via its single-module path, etc. External
     * observers use object identity to detect a new cycle even when the previous one completes
     * very quickly. Initialised to an already-completed sentinel so callers never see {@code null}.
     */
    private final AtomicReference<RegisteredCompilation> currentCompilation =
            new AtomicReference<>(RegisteredCompilation.completed());

    public RegisteredCompilation getCurrentCompilation() {
        return currentCompilation.get();
    }

    private volatile XlsModuleSyntaxNode xlsModuleSyntaxNode;
    private final Map<String, Set<XlsModuleSyntaxNode>> xlsModuleSyntaxNodesPerProject = new ConcurrentHashMap<>();
    private final Collection<XlsModuleSyntaxNode> xlsModuleSyntaxNodes = ConcurrentHashMap.newKeySet();
    /** Learns the tables a compilation of a module finds renamed. */
    private final StaleTableIds.Compilations tableIdChanges = new StaleTableIds.Compilations();
    /** The warnings about the localization files of the project, and about the calls of {@code msg} of its modules. */
    private final ProjectLocalization localization = new ProjectLocalization();
    /**
     * The messages about the datatypes and the fields no table of the project uses, by the source of the module that
     * declares them. Found once the whole project is compiled: a module alone does not see the modules that use its
     * datatypes. A module read again, after a write, a restore or a change by another program, drops them: they would
     * point at cells that moved. They come back with the next check, and stay until the one after it; the source names
     * a module the same way in every compilation. They name the project they are about, as the module open is read
     * apart from them.
     */
    private final AtomicReference<Lint> datatypeUsage = new AtomicReference<>(Lint.NONE);
    /**
     * Whether the datatypes were checked once the module opened last compiled, as the whole of a project of one
     * module. Guarded by this model.
     */
    private boolean datatypeUsageCheckedWithModule;
    /** The messages of the project the session reads the localization of, kept between its requests. */
    @Getter
    private final LocalizationCache localizationCache = new LocalizationCache();
    /** The node the last compilation of each project answers for it with. See {@link #replaceProjectNode}. */
    private final Map<String, XlsModuleSyntaxNode> projectSyntaxNodes = new ConcurrentHashMap<>();

    /** How long the notifier waits for the next update before its thread ends. */
    private static final Duration NOTIFIER_KEEP_ALIVE = Duration.ofMinutes(1);

    /**
     * Delivers {@link ProjectStatusChangedEvent}s outside the compilation threads.
     * Per-module completion listeners run while the compilation monitor is held, so the
     * status update is handed off here instead of being published inline. A single worker
     * keeps the updates ordered and guarantees no compilation lock is held while the
     * model monitor is acquired to read the current status.
     */
    private final ExecutorService statusNotifier = statusNotifier(NOTIFIER_KEEP_ALIVE);

    /**
     * Set while a status update is on its way to the notifier.
     *
     * <p>The notifier reads the status when it runs, not when it was asked to, so changes arriving in a row
     * are one update rather than one each — a project of fifty modules reports fifty times, not fifty times
     * fifty.
     */
    private final AtomicBoolean statusUpdateHandedOff = new AtomicBoolean();

    @Getter
    private volatile Module moduleInfo;
    private long moduleLastModified;

    /** The files of the project open as it was compiled, or nothing when no project is open. */
    private final AtomicReference<@Nullable ProjectFiles> compiledFiles = new AtomicReference<>();

    /** Whether the files of the project open changed since it was compiled, as last noted. */
    private volatile boolean projectFilesChanged;

    /**
     * The size and the modification time each workbook had when the local history last took it, or found it taken: a
     * workbook that still has them is the version the history holds.
     */
    private final Map<File, String> keptInHistory = new ConcurrentHashMap<>();

    private final WebStudioWorkspaceDependencyManagerFactory webStudioWorkspaceDependencyManagerFactory;
    @Getter
    private volatile WebStudioWorkspaceRelatedDependencyManager webStudioWorkspaceDependencyManager;

    /** The session this model belongs to, which knows the projects of the workspace and how they are addressed. */
    @Getter
    private final WebStudio studio;

    private final TestSuiteExecutor testSuiteExecutor;

    /**
     * For tests only
     */
    ProjectModel(WebStudio studio) {
        this(studio, null);
    }

    public ProjectModel(WebStudio studio, TestSuiteExecutor testSuiteExecutor) {
        this.studio = studio;
        this.webStudioWorkspaceDependencyManagerFactory = new WebStudioWorkspaceDependencyManagerFactory(studio);
        this.testSuiteExecutor = testSuiteExecutor;
    }

    public CompiledOpenClass getCompiledOpenClass() {
        return compiledOpenClass.get();
    }

    public CompiledOpenClass getOpenedModuleCompiledOpenClass() {
        return openedModuleCompiledOpenClass.get();
    }

    /**
     * The business properties of the opened project: the built-in ones under those its folder
     * {@code business-properties} and its dependencies declare.
     *
     * <p>They are read from the compiled module, so a project that is not compiled yet answers with the built-in
     * ones.
     */
    public PropertyModel getPropertyModel() {
        var module = openedModule();
        return module == null ? PropertyModel.builtIn() : module.getPropertyModel();
    }

    /** The definitions of the table properties of the opened project; see {@link #getPropertyModel()}. */
    public PropertyDefinitions getPropertyDefinitions() {
        var module = openedModule();
        return module == null ? PropertyDefinitions.builtIn() : module.getPropertyDefinitions();
    }

    private @Nullable XlsModuleOpenClass openedModule() {
        var compiled = openedModuleCompiledOpenClass.get();
        return compiled != null && compiled.getOpenClassWithErrors() instanceof XlsModuleOpenClass module ? module
                : null;
    }

    public synchronized RulesProject getProject() {
        return studio.getCurrentProject();
    }

    public synchronized TableSyntaxNode findNode(String url) {
        var parsedUrl = new XlsUrlParser(url);

        return findNode(parsedUrl);
    }

    private boolean findInCompositeGrid(CompositeGrid compositeGrid, XlsUrlParser p1) {
        for (IGridTable gridTable : compositeGrid.getGridTables()) {
            if (gridTable.getGrid() instanceof CompositeGrid nestedGrid) {
                if (findInCompositeGrid(nestedGrid, p1)) {
                    return true;
                }
            } else {
                if (p1.intersects(gridTable.getUriParser())) {
                    return true;
                }
            }
        }
        return false;
    }

    private TableSyntaxNode findNode(XlsUrlParser p1) {
        Collection<TableSyntaxNode> nodes = getAllTableSyntaxNodes();
        for (TableSyntaxNode node : nodes) {
            if (p1.intersects(node.getGridTable().getUriParser())) {
                if (XlsNodeTypes.XLS_TABLEPART == node.getNodeType()) {
                    var compositeNode = findCompositeNode(nodes, p1);
                    if (compositeNode != null) {
                        return compositeNode;
                    }
                }
                return node;
            }
        }

        return null;
    }

    /**
     * The node of the table whose composite grid holds the cell, or {@code null} if no such table.
     */
    private @Nullable TableSyntaxNode findCompositeNode(Collection<TableSyntaxNode> nodes, XlsUrlParser p1) {
        for (TableSyntaxNode tableSyntaxNode : nodes) {
            var table = tableSyntaxNode.getGridTable();
            if (table.getGrid() instanceof CompositeGrid compositeGrid
                    && findInCompositeGrid(compositeGrid, p1)) {
                return tableSyntaxNode;
            }
        }
        return null;
    }

    public synchronized @Nullable TableSyntaxNode getTableByUri(String uri) {
        return findTable(tableSyntaxNode -> Objects.equals(uri, tableSyntaxNode.getUri()));
    }

    public synchronized @Nullable TableSyntaxNode getNodeById(String id) {
        return findTable(tableSyntaxNode -> Objects.equals(id, tableSyntaxNode.getId()));
    }

    /** The first table the predicate accepts: of the opened module first, then of the whole project. */
    private @Nullable TableSyntaxNode findTable(Predicate<TableSyntaxNode> predicate) {
        for (TableSyntaxNode tableSyntaxNode : getTableSyntaxNodes()) {
            if (predicate.test(tableSyntaxNode)) {
                return tableSyntaxNode;
            }
        }
        for (TableSyntaxNode tableSyntaxNode : getAllTableSyntaxNodes()) {
            if (predicate.test(tableSyntaxNode)) {
                return tableSyntaxNode;
            }
        }
        return null;
    }

    private List<OpenLMessage> getMessagesByTsn(TableSyntaxNode tableSyntaxNode,
                                                Severity severity,
                                                Collection<OpenLMessage> openLMessages) {
        var messages = new ArrayList<OpenLMessage>();
        for (OpenLMessage openLMessage : openLMessages) {
            if (openLMessage.getSourceLocation() != null && openLMessage.getSeverity() == severity) {
                var xlsUrlParser = new XlsUrlParser(openLMessage.getSourceLocation());
                if (tableSyntaxNode.getUriParser().intersects(xlsUrlParser)) {
                    messages.add(openLMessage);
                }
            }
        }
        return messages;
    }

    /**
     * The messages of one severity about the table of the URI. A project without a message of that severity answers
     * without looking for the table.
     */
    public List<OpenLMessage> getMessagesByTsn(String uri, Severity severity) {
        var messages = messagesOf(getCompiledOpenClass(), severity);
        if (messages.stream().noneMatch(message -> message.getSeverity() == severity)) {
            return List.of();
        }
        return getMessagesByTsn(getTableByUri(uri), severity, messages);
    }

    public List<OpenLMessage> getOpenedModuleMessagesByTsn(String uri, Severity severity) {
        var tableSyntaxNode = getTableByUri(uri);
        return getMessagesByTsn(tableSyntaxNode, severity, messagesOf(getOpenedModuleCompiledOpenClass(), severity));
    }

    /** The messages a read of one severity looks among: the checks made apart from the compilation raise no error. */
    private Collection<OpenLMessage> messagesOf(@Nullable CompiledOpenClass compiled, Severity severity) {
        if (severity == Severity.ERROR) {
            return compiled == null ? List.of() : compiled.getAllMessages();
        }
        return withCheckMessages(compiled);
    }

    public synchronized List<OpenLMessage> getErrorsByUri(String uri) {
        return getMessagesByTsn(uri, Severity.ERROR);
    }

    public synchronized @Nullable IOpenMethod getMethod(String tableUri) {
        if (!isCompiledSuccessfully()) {
            return null;
        }
        var openClass = compiledOpenClass.get().getOpenClassWithErrors();
        return getOpenClassMethod(tableUri, openClass);
    }

    public synchronized @Nullable IOpenMethod getOpenedModuleMethod(String tableUri) {
        if (!isOpenedModuleCompiledSuccessfully()) {
            return null;
        }
        var openClass = openedModuleCompiledOpenClass.get().getOpenClassWithErrors();
        return getOpenClassMethod(tableUri, openClass);
    }

    private synchronized @Nullable IOpenMethod getOpenClassMethod(String tableUri, IOpenClass openClass) {
        for (IOpenMethod method : openClass.getMethods()) {
            IOpenMethod resolvedMethod;

            if (method instanceof OpenMethodDispatcher dispatcher) {
                resolvedMethod = resolveMethodDispatcher(dispatcher, tableUri);
                if (resolvedMethod != null) {
                    return method;
                }
            } else {
                resolvedMethod = resolveMethod(method, tableUri);
            }

            if (resolvedMethod != null) {
                return resolvedMethod;
            }
        }

        // for methods that exist in module but not included in
        // CompiledOpenClass
        // e.g. elder inactive versions of methods
        var tsn = getNode(tableUri);
        if (tsn != null && tsn.getMember() instanceof IOpenMethod tableMethod) {
            return WrapperLogic.wrapOpenMethod(tableMethod, (XlsModuleOpenClass) openClass, false);
        }

        return null;
    }

    private IOpenMethod resolveMethodDispatcher(OpenMethodDispatcher method, String uri) {
        List<IOpenMethod> candidates = method.getCandidates();

        for (IOpenMethod candidate : candidates) {
            var resolvedMethod = resolveMethod(candidate, uri);

            if (resolvedMethod != null) {
                return resolvedMethod;
            }
        }

        return null;
    }

    private @Nullable IOpenMethod getMethodFromDispatcher(OpenMethodDispatcher method, String uri) {
        List<IOpenMethod> candidates = method.getCandidates();

        for (IOpenMethod candidate : candidates) {
            var resolvedMethod = resolveMethod(candidate, uri);
            if (resolvedMethod != null) {
                return WrapperLogic.wrapOpenMethod(resolvedMethod, method.getDeclaringClass(), false);
            }
        }

        return null;
    }

    private IOpenMethod resolveMethod(IOpenMethod method, String uri) {

        if (isInstanceOfTable(method, uri)) {
            // Skip Alias tables to find original one
            if (method instanceof ExecutableRulesMethod executableRulesMethod && executableRulesMethod.isAlias()) {
                return null;
            }
            return method;
        }

        return null;
    }

    /**
     * Checks that {@link IOpenMethod} object is instance that represents the given {@link TableSyntaxNode} object.
     * Actually, {@link IOpenMethod} object must have the same syntax node as given one. If given method is instance of
     * {@link OpenMethodDispatcher} <code>false</code> value will be returned.
     *
     * @param method method to check
     * @return <code>true</code> if {@link IOpenMethod} object represents the given table syntax node;
     * <code>false</code> - otherwise
     */
    private boolean isInstanceOfTable(IOpenMethod method, String uri) {

        var metaInfo = method.getInfo();

        return metaInfo != null && uri.equals(metaInfo.getSourceUrl());
    }

    public synchronized TableSyntaxNode getNode(@Nullable String tableUri) {
        TableSyntaxNode tsn = null;
        if (tableUri != null) {
            tsn = getTableByUri(tableUri);
            if (tsn == null) {
                tsn = findNode(tableUri);
            }
        }
        return tsn;
    }

    public synchronized @Nullable IOpenLTable getTable(String tableUri) {
        var tsn = getNode(tableUri);
        return tsn == null ? null : new TableSyntaxNodeAdapter(tsn);
    }

    public synchronized @Nullable IOpenLTable getTableById(String id) {
        initProjectHistory();
        var tsn = getNodeById(id);
        return tsn == null ? null : new TableSyntaxNodeAdapter(tsn);
    }

    public @Nullable IGridTable getGridTable(String tableUri) {
        var tsn = getNode(tableUri);
        return tsn == null ? null : tsn.getGridTable();
    }

    /**
     * Gets test methods for method by uri.
     *
     * @param forTable uri for method table
     * @return test methods
     */
    public TestSuiteMethod[] getTestMethods(String forTable, boolean currentOpenedModule) {
        IOpenMethod method = currentOpenedModule ? getOpenedModuleMethod(forTable) : getMethod(forTable);
        if (method != null) {
            return ProjectHelper.testers(method,
                    currentOpenedModule ? openedModuleCompiledOpenClass.get() : compiledOpenClass.get());
        }
        return new TestSuiteMethod[0];
    }

    /**
     * Gets all test methods for method by uri.
     *
     * @param tableUri uri for method table
     * @return all test methods, including tests with test cases, runs with filled runs, tests without cases(empty),
     * runs without any parameters and tests without cases and runs.
     */
    public IOpenMethod[] getTestAndRunMethods(String tableUri) {
        var method = getMethod(tableUri);
        if (method != null) {
            return compiledOpenClass.get().getOpenClassWithErrors().getMethods().stream()
                    .filter(tester -> tester instanceof TestSuiteMethod testSuiteMethod
                            && ProjectHelper.isTestForMethod(testSuiteMethod, method))
                    .toArray(IOpenMethod[]::new);
        }
        return IOpenMethod.EMPTY_ARRAY;
    }

    public TestSuiteMethod @Nullable[] getAllTestMethods() {
        // Read once: opening another module empties this between the question and the answer.
        var compiled = this.compiledOpenClass.get();
        return compiled != null && isCompiledSuccessfully() ? ProjectHelper
                .allTesters(compiled.getOpenClassWithErrors()) : null;
    }

    public TestSuiteMethod @Nullable[] getOpenedModuleTestMethods() {
        var compiled = this.openedModuleCompiledOpenClass.get();
        return compiled != null && isOpenedModuleCompiledSuccessfully() ? ProjectHelper
                .allTesters(compiled.getOpenClassWithErrors()) : null;
    }

    public WorkbookSyntaxNode[] getWorkbookNodes() {
        if (!isCompiledSuccessfully()) {
            return new WorkbookSyntaxNode[0];
        }

        return getXlsModuleNode().getWorkbookSyntaxNodes();
    }

    /**
     * How far the compilation of this project has come, and what it has raised.
     *
     * <p>Answered without the model's own lock: a compilation holds that lock from its first module to its
     * last, and a reader asking how it is going must not be made to wait for it to end. What the answer reads
     * are the results already published by the compilation, so a status read a moment before a module finishes
     * simply does not count that module — the next read does.
     *
     * <p>Only the modules the compilation takes in are counted. A dependency project that is not included
     * automatically counts with the modules the project uses, which are found as the modules using them compile.
     *
     * <p>The localization files of the project are checked before any module, and count as the first step of the
     * compilation when the project has them; their warnings are told from then on.
     */
    public ProjectCompilationStatus getCompilationStatus() {
        var module = this.moduleInfo;
        var status = ProjectCompilationStatus.newBuilder();
        if (module == null) {
            return status.build();
        }
        localization.addTo(status);
        // The messages of the linter are those of the last compilation of the project until the next one tells them
        status.addMessages(projectLint(module));
        if (compilesAlone(module)) {
            return compiledAloneStatus(status);
        }
        var dependencyManager = this.webStudioWorkspaceDependencyManager;
        if (dependencyManager == null) {
            return status.build();
        }
        var loaders = dependencyManager.findLoadersCompiledWith(module.getProject());
        if (isProjectCompilationCompleted()) {
            return compiledThroughStatus(status, loaders);
        }
        for (IDependencyLoader loader : loaders) {
            countWhileCompiling(status, loader, module);
        }
        return status.build();
    }

    /** Whether opening the module compiles it alone, leaving out the modules it does not depend on. */
    private static boolean compilesAlone(Module module) {
        return module.getWebstudioConfiguration() != null
                && module.getWebstudioConfiguration().isCompileThisModuleOnly();
    }

    /** A module compiled on its own is the whole cycle: one module, counted as finished, with its messages. */
    private ProjectCompilationStatus compiledAloneStatus(ProjectCompilationStatus.Builder status) {
        addCompiledMessages(status);
        return status.addModulesCompiled(1).addModulesCount(1).build();
    }

    /** A project compiled through has every module it took in compiled, and its messages are the project's. */
    private ProjectCompilationStatus compiledThroughStatus(ProjectCompilationStatus.Builder status,
                                                           Collection<IDependencyLoader> loaders) {
        addCompiledMessages(status);
        var modules = (int) loaders.stream().filter(loader -> !loader.isProjectLoader()).count();
        return status.addModulesCount(modules).addModulesCompiled(modules).build();
    }

    /** The messages of what was compiled last. */
    private void addCompiledMessages(ProjectCompilationStatus.Builder status) {
        var compiled = this.compiledOpenClass.get();
        if (compiled != null) {
            status.addMessages(compiled.getAllMessages());
        }
    }

    /** What one loader adds while the project is still compiling: a module of it, or another project's messages. */
    private void countWhileCompiling(ProjectCompilationStatus.Builder status,
                                     IDependencyLoader loader,
                                     Module module) {
        if (loader.isProjectLoader()) {
            addOtherProjectMessages(status, loader, module);
            return;
        }
        status.addModulesCount(1);
        var opened = isOpenedModule(loader, module) ? this.openedModuleCompiledOpenClass.get() : null;
        if (opened != null) {
            // The messages of the module include those of its dependencies; the status drops the duplicates.
            status.addMessages(opened.getAllMessages()).addModulesCompiled(1);
            return;
        }
        // Fallback path for the opened module BEFORE setModuleInfo publishes
        // `openedModuleCompiledOpenClass` (the loader's ref is set by then),
        // and the canonical path for all other module loaders.
        var compiledDependency = loader.getRefToCompiledDependency();
        if (compiledDependency != null) {
            status.addMessages(compiledDependency.getCompiledOpenClass().getMessages()).addModulesCompiled(1);
        }
    }

    /** The messages a project other than the module's own carries into the status, once it has compiled. */
    private static void addOtherProjectMessages(ProjectCompilationStatus.Builder status,
                                                IDependencyLoader loader,
                                                Module module) {
        if (Objects.equals(loader.getProject(), module.getProject())) {
            return;
        }
        var compiled = loader.getRefToCompiledDependency();
        if (compiled != null) {
            status.addMessages(compiled.getCompiledOpenClass().getMessages());
        }
    }

    /** Whether the loader is the one of the module being read. */
    private static boolean isOpenedModule(IDependencyLoader loader, Module module) {
        return Objects.equals(loader.getModule().getName(), module.getName())
                && Objects.equals(loader.getProject(), module.getProject());
    }

    /**
     * What the compilation raised, together with the messages of the checks made apart from it: about the calls of
     * {@code msg}, on the cells the calls are written in, and about the datatypes and the fields no table uses, on the
     * tables that declare them.
     */
    public Collection<OpenLMessage> getModuleMessages() {
        return withCheckMessages(getCompiledOpenClass());
    }

    private Collection<OpenLMessage> withCheckMessages(@Nullable CompiledOpenClass compiled) {
        if (compiled == null) {
            return Collections.emptyList();
        }
        // The module and the modules it depends on, as the compilation tells their messages too.
        var modules = ValidationUtils.modulesOf(compiled.getOpenClassWithErrors());
        var calls = localization.callMessages(modules);
        var unused = lintOf(modules);
        if (calls.isEmpty() && unused.isEmpty()) {
            return compiled.getAllMessages();
        }
        var messages = new ArrayList<>(compiled.getAllMessages());
        messages.addAll(calls);
        messages.addAll(unused);
        return messages;
    }

    /** The messages of the linter about the modules: their datatypes and fields no table of the project uses. */
    private List<OpenLMessage> lintOf(Collection<XlsModuleOpenClass> modules) {
        var module = this.moduleInfo;
        if (module != null && isLintHidden(module)) {
            return List.of();
        }
        var usage = datatypeUsage.get().bySource();
        return modules.stream()
                .map(ProjectModel::sourceOf)
                .filter(Objects::nonNull)
                .flatMap(source -> usage.getOrDefault(source, List.of()).stream())
                .toList();
    }

    /**
     * The messages of the linter about the project of the module: none while those kept are of the project open before,
     * which a switch to another project drops right after it names the new module.
     */
    private List<OpenLMessage> projectLint(Module module) {
        var lint = datatypeUsage.get();
        if (isLintHidden(module) || !folderOf(module.getProject()).equals(lint.folder())) {
            return List.of();
        }
        return lint.bySource().values().stream().flatMap(List::stream).toList();
    }

    /** The folder of a project, as the messages of the linter name it. */
    private static Path folderOf(ProjectDescriptor project) {
        return project.getProjectFolder().toAbsolutePath().normalize();
    }

    /**
     * The messages of the linter about a project, by the source of the module that declares the types they are about,
     * and the folder of the project.
     */
    private record Lint(@Nullable Path folder, Map<String, List<OpenLMessage>> bySource) {
        /** No message, about no project. */
        static final Lint NONE = new Lint(null, Map.of());
    }

    /**
     * Whether no message of the linter is told: while a module of a project of several compiles alone, the modules
     * that may use its datatypes are not compiled with it.
     */
    private static boolean isLintHidden(Module module) {
        return compilesAlone(module) && hasSeveralModules(module.getProject());
    }

    /**
     * The messages about the datatypes and the fields no table of the compiled project uses, by the source of the
     * module that declares them. Only the modules of the files of the project are checked: a module may depend on a
     * module of another project, whose datatypes this one has no reason to use and whose errors leave its tables as they
     * are.
     *
     * <p>The check only informs, so a failure of it leaves the compilation as it is: it is logged, and nothing is
     * told.
     */
    private static Lint checkDatatypeUsage(CompiledOpenClass project, ProjectDescriptor descriptor) {
        var folder = folderOf(descriptor);
        try {
            var bySource = DatatypeUsageCheck.check(project, module -> isIn(module, folder))
                    .entrySet()
                    .stream()
                    .collect(Collectors.toUnmodifiableMap(found -> sourceOf(found.getKey()), Map.Entry::getValue));
            return new Lint(folder, bySource);
        } catch (RuntimeException | LinkageError e) {
            log.warn("Failed to check which datatypes the project uses.", e);
            return Lint.NONE;
        }
    }

    /** Whether a module is compiled from a file of the given project folder. */
    private static boolean isIn(XlsModuleOpenClass module, Path folder) {
        return sourceModuleOf(module) instanceof IProjectSourceCodeModule source
                && folder.equals(source.getProjectFolder().toAbsolutePath().normalize());
    }

    /** The source a module is compiled from, such as its workbook, or {@code null} for a module of no source. */
    private static @Nullable String sourceOf(XlsModuleOpenClass module) {
        var metaInfo = module.getXlsMetaInfo();
        return metaInfo == null ? null : metaInfo.getSourceUrl();
    }

    private static @Nullable IOpenSourceCodeModule sourceModuleOf(XlsModuleOpenClass module) {
        var metaInfo = module.getXlsMetaInfo();
        return metaInfo == null ? null : metaInfo.getXlsModuleNode().getModule();
    }

    /** Whether the project has several modules: one module alone does not see the others that may use its types. */
    private static boolean hasSeveralModules(ProjectDescriptor project) {
        return project.getModules().size() > 1;
    }

    public @Nullable XlsModuleSyntaxNode getXlsModuleNode() {

        if (!isCompiledSuccessfully()) {
            return null;
        }

        return xlsModuleSyntaxNode;
    }

    private XlsModuleSyntaxNode findXlsModuleSyntaxNode(CompiledOpenClass compiledOpenClass) {
        var xmi = (XlsMetaInfo) compiledOpenClass.getOpenClassWithErrors().getMetaInfo();
        return xmi == null ? null : xmi.getXlsModuleNode();
    }

    /**
     * Check is the table is partial
     */
    public boolean isTablePart(String uri) {
        return GridTableUtils.isAssembledFromParts(getGridTable(uri));
    }

    /**
     * Whether the opened module holds the table at the given location.
     *
     * <p>A module holds the tables written in its workbook. It also holds the tables the compiler built to choose
     * between the versions of an overloaded rule: such a table sits in no workbook, in the module or in the virtual
     * module of the whole project, so it is read through the module it is reached from.
     *
     * @param tableUri location the engine knows the table at
     * @return {@code true} when the table is written in the opened module or is one the compiler built
     */
    public synchronized boolean holdsTable(@Nullable String tableUri) {
        var module = moduleInfo;
        return tableUri != null && module != null && (module.containsTable(tableUri)
                || inCompilersWorkbook(tableUri) && generatedTables().anyMatch(tsn -> tableUri.equals(tsn.getUri())));
    }

    /**
     * Whether the location is in a workbook the engine built itself, the only place a table the compiler built to
     * choose between the versions of a rule can be.
     *
     * @param tableUri location the engine knows a table at
     * @return {@code true} for a location in such a workbook
     */
    public static boolean inCompilersWorkbook(@Nullable String tableUri) {
        return tableUri != null && tableUri.startsWith(XlsHelper.VIRTUAL_WORKBOOK_URI_PREFIX);
    }

    /**
     * The tables the compiler built for the opened module: in the module, and in the virtual module of its whole
     * project. A table built in another module, or in a project this one depends on, is not among them.
     */
    private Stream<TableSyntaxNode> generatedTables() {
        var module = moduleInfo;
        var project = module == null ? null : module.getProject();
        var projectNodes = project == null ? Set.<XlsModuleSyntaxNode>of()
                : xlsModuleSyntaxNodesPerProject.getOrDefault(project.getName(), Set.of());
        return Stream.concat(Arrays.stream(getTableSyntaxNodes()),
                        projectNodes.stream()
                                .filter(node -> node.getModule() instanceof VirtualSourceCodeModule)
                                .map(XlsModuleSyntaxNode::getXlsTableSyntaxNodes)
                                .filter(Objects::nonNull)
                                .flatMap(Arrays::stream))
                .filter(ProjectModel::isBuiltByCompiler);
    }

    /**
     * Whether the table is one the compiler built to choose between the versions of an overloaded rule. It is built
     * again from those versions at every compilation, so it is read and never written or run.
     *
     * @return {@code true} for such a table
     */
    public boolean isGeneratedTable(IOpenLTable table) {
        return table instanceof TableSyntaxNodeAdapter adapter && isBuiltByCompiler(adapter.getSyntaxNode());
    }

    /**
     * Whether the node is a table the compiler built to choose between the versions of an overloaded rule.
     *
     * <p>Such a table is written into a workbook of the compiler's own, which has no file: the engine locates it
     * under {@link XlsHelper#VIRTUAL_WORKBOOK_URI_PREFIX}. A table its author wrote in a workbook under the name the
     * compiler gives such a table is the author's own, listed, written and run as any other.
     *
     * @param tsn the node of the table
     * @return {@code true} for a table the compiler built
     */
    public static boolean isBuiltByCompiler(TableSyntaxNode tsn) {
        return inCompilersWorkbook(tsn.getUri()) && XlsNodeTypes.XLS_DT.toString().equals(tsn.getType())
                && DispatcherTablesBuilder.isDispatcherTable(tsn);
    }

    /**
     * The tables of the given scope the selectors accept, in the order the modules hold them in: workbook by
     * workbook, sheet by sheet, and top to bottom within a sheet. A caller that lists them for a reader puts
     * them in the order that reader asks for.
     */
    public synchronized List<IOpenLTable> search(Predicate<TableSyntaxNode> selectors, SearchScope searchScope) {
        return getSearchScopeData(searchScope).stream()
                .filter(tableSyntaxNode -> !XlsNodeTypes.XLS_TABLEPART.toString().equals(tableSyntaxNode.getType()))
                .filter(tsn -> !isBuiltByCompiler(tsn))
                .filter(selectors)
                .<IOpenLTable>map(TableSyntaxNodeAdapter::new)
                .toList();
    }

    /**
     * Listens to the module's workbooks, so that a write to one of them is kept as a revision of the project.
     *
     * <p>A workbook already listened to is left alone, and a module compiled afresh is listened to again: the
     * workbooks it was compiled from are new ones.
     */
    public synchronized void initProjectHistory() {
        var workbookNodes = getWorkbookNodes();
        var module = moduleInfo;
        if (workbookNodes != null && module != null) {
            for (WorkbookSyntaxNode workbookSyntaxNode : workbookNodes) {
                listen(workbookSyntaxNode.getWorkbookSourceCodeModule(), module);
            }
        }
    }

    /**
     * Listens to the workbook a table of another module of the project stands in, as {@link #initProjectHistory()}
     * listens to the workbooks of this module: a write to it is kept as a revision of that module, and the project is
     * marked modified.
     *
     * <p>The other modules of the project are compiled as dependencies of this one, and nothing listens to their
     * workbooks otherwise. A write that reaches their tables through this module, such as the formatting of every
     * table of the project, asks here before it writes. A workbook already listened to is left alone, and a table read
     * from no workbook has none to listen to.
     *
     * @param table  a table, as this module compiled it
     * @param module the module of the project the table belongs to
     */
    public synchronized void initProjectHistory(TableSyntaxNode table, Module module) {
        Optional.ofNullable(table.getXlsSheetSourceCodeModule())
                .map(XlsSheetSourceCodeModule::getWorkbookSource)
                .ifPresent(workbook -> listen(workbook, module));
    }

    /**
     * Keeps the writes to a workbook in the history of a module of this project. A workbook already listened to is
     * left alone, and a model outside a workspace keeps no history.
     *
     * <p>A write to a Markdown file marks the project modified, but keeps no history yet: the files of a module folder
     * would share the history of the module, which tells no file from another.
     */
    private void listen(XlsWorkbookSourceCodeModule workbook, Module module) {
        if (workbook.getListeners().stream().anyMatch(XlsModificationListener.class::isInstance)) {
            return;
        }
        var repository = getLocalRepository();
        var storagePath = historyFolderOf(module);
        if (repository != null && storagePath != null) {
            var history = FileTypeHelper.isMarkdownFile(workbook.getUri()) ? null : storagePath;
            workbook.addListener(new XlsModificationListener(repository, history));
        }
    }

    /**
     * Describes the project in a folder as its repository holds it: no module is found in a file the repository
     * ignores, such as a workbook in the output folder of a build of a project edited in place.
     */
    private ProjectDescriptor resolve(Path projectFolder) throws ProjectResolvingException {
        var repository = getLocalRepository();
        Predicate<Path> ignored = repository == null ? file -> false : repository::ignores;
        return studio.getProjectResolver().resolve(projectFolder, ignored);
    }

    /**
     * Where this project's edits are kept: the folder of a project edited in place, else the workspace. Nothing when
     * the model stands outside a workspace.
     */
    private @Nullable LocalRepository getLocalRepository() {
        var workspace = studio.getUserWorkspace();
        if (workspace == null) {
            return null;
        }
        var project = studio.getCurrentProject();
        return project != null
                ? project.getLocalRepository()
                : workspace.getLocalWorkspace().getRepository(studio.getCurrentRepositoryId());
    }

    public synchronized TableSyntaxNode[] getTableSyntaxNodes() {
        if (isCompiledSuccessfully()) {
            var moduleSyntaxNode = getXlsModuleNode();
            return moduleSyntaxNode.getXlsTableSyntaxNodes();
        }

        return TableSyntaxNode.EMPTY_ARRAY;
    }

    /**
     * The tables of every module the compilation of the project takes in, compiled so far.
     *
     * <p>A dependency project that is not included automatically brings only the tables of the modules the project
     * uses, even when other modules of it were compiled for another project.
     */
    public synchronized Set<TableSyntaxNode> getAllTableSyntaxNodes() {
        if (webStudioWorkspaceDependencyManager == null) {
            return new LinkedHashSet<>();
        }
        var loaders = webStudioWorkspaceDependencyManager.findLoadersCompiledWith(getProjectDescriptor());
        var wholeProjects = loaders.stream()
                .filter(IDependencyLoader::isProjectLoader)
                .map(loader -> loader.getProject().getName())
                .collect(Collectors.toSet());
        var usedModules = loaders.stream()
                .filter(loader -> !loader.isProjectLoader() && !wholeProjects.contains(loader.getProject().getName()))
                .map(ProjectModel::moduleNodeOf)
                .filter(Objects::nonNull);
        var modules = Stream.concat(
                wholeProjects.stream().flatMap(project -> getModuleSyntaxNodesByProject(project).stream()),
                usedModules);
        return tablesOf(modules);
    }

    /**
     * The compiled module that holds a table: the module open, or a module it depends on.
     *
     * <p>A table can be bound alone against it, in the types and methods the module was compiled with.
     *
     * @param table the table, as the compile of its module read it
     * @return the module, or {@code null} while no compile holds the table
     */
    public synchronized @Nullable XlsModuleOpenClass compiledModuleOf(TableSyntaxNode table) {
        return compiledModuleOf(TableIds.moduleOf(table));
    }

    /**
     * The compiled module of a module, as its last compile read it: the module open, or a module it depends on.
     *
     * <p>A table written into the module can be bound alone against it, before the module is compiled again.
     *
     * @param module the module, as its last compile read it
     * @return the module, or {@code null} while no compile holds it
     */
    public synchronized @Nullable XlsModuleOpenClass compiledModuleOf(@Nullable XlsModuleSyntaxNode module) {
        if (module == null) {
            return null;
        }
        var dependencies = webStudioWorkspaceDependencyManager == null
                ? Stream.<CompiledOpenClass>empty()
                : webStudioWorkspaceDependencyManager.findLoadersCompiledWith(getProjectDescriptor())
                .stream()
                .map(IDependencyLoader::getRefToCompiledDependency)
                .filter(Objects::nonNull)
                .map(CompiledDependency::getCompiledOpenClass);
        return Stream.concat(Stream.of(openedModuleCompiledOpenClass.get(), compiledOpenClass.get()), dependencies)
                .map(ValidationUtils::moduleOf)
                .filter(compiled -> compiled != null && compiled.getXlsMetaInfo() != null
                        && compiled.getXlsMetaInfo().getXlsModuleNode() == module)
                .findFirst()
                .orElse(null);
    }

    private static @Nullable XlsModuleSyntaxNode moduleNodeOf(IDependencyLoader loader) {
        var compiled = loader.getRefToCompiledDependency();
        return compiled != null
                && compiled.getCompiledOpenClass().getOpenClassWithErrors().getMetaInfo() instanceof XlsMetaInfo metaInfo
                ? metaInfo.getXlsModuleNode()
                : null;
    }

    /**
     * Returns the owning project name for each table syntax node, including tables that come from dependency projects.
     * Lets callers attribute a table to its project even when the project graph spans several projects.
     *
     * @return table syntax node to owning project name
     */
    public synchronized Map<TableSyntaxNode, String> getTableSyntaxNodeProjects() {
        var index = new IdentityHashMap<TableSyntaxNode, String>();
        xlsModuleSyntaxNodesPerProject.forEach((projectName, moduleNodes) -> moduleNodes.stream()
                .map(XlsModuleSyntaxNode::getXlsTableSyntaxNodes)
                .filter(Objects::nonNull)
                .flatMap(Arrays::stream)
                .forEach(tsn -> index.put(tsn, projectName)));
        return index;
    }

    private synchronized Set<TableSyntaxNode> getCurrentProjectTableSyntaxNodes() {
        return Optional.ofNullable(studio.getCurrentProjectDescriptor())
                .map(ProjectDescriptor::getName)
                .map(this::getModuleSyntaxNodesByProject)
                .map(nodes -> tablesOf(nodes.stream().filter(Objects::nonNull)))
                .orElse(Collections.emptySet());
    }

    /**
     * The tables the given modules hold, workbook by workbook and top to bottom within a sheet.
     *
     * <p>A module keeps its own tables in the order the compiler read them, but the modules themselves are
     * gathered as they compile, which is no order at all. They are read by the workbook each is written in, so
     * that a listing spanning several of them reads the same way twice.
     */
    private static Set<TableSyntaxNode> tablesOf(Stream<XlsModuleSyntaxNode> modules) {
        return modules
                .sorted(Comparator.comparing(ProjectModel::workbookOf, String.CASE_INSENSITIVE_ORDER))
                .map(XlsModuleSyntaxNode::getXlsTableSyntaxNodes)
                .filter(Objects::nonNull)
                .flatMap(Arrays::stream)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** The workbook a module is written in, which is what tells one module from another. */
    private static String workbookOf(XlsModuleSyntaxNode module) {
        return Optional.ofNullable(module.getModule()).map(IOpenSourceCodeModule::getUri).orElse("");
    }


    private OverloadedMethodsDictionary makeMethodNodesDictionary(TableSyntaxNode[] tableSyntaxNodes) {

        // Create open methods dictionary that organizes
        // open methods in groups using their meta info.
        // Dictionary contains required information what will be used to create
        // groups of methods in tree.
        // author: Alexey Gamanovich
        //
        List<TableSyntaxNode> executableNodes = getAllExecutableTables(tableSyntaxNodes);
        var methodNodesDictionary = new OverloadedMethodsDictionary();
        methodNodesDictionary.addAll(executableNodes);

        return methodNodesDictionary;
    }

    public OverloadedMethodsDictionary getMethodNodesDictionary() {
        var tableSyntaxNodes = getTableSyntaxNodes();
        return makeMethodNodesDictionary(tableSyntaxNodes);
    }

    /**
     * Builds the overloaded-methods dictionary across every module of the project, not only the opened one. It tells
     * the versions of a table apart, by the values of their dimension properties, wherever they are written, including
     * the modules that are not opened.
     */
    public synchronized OverloadedMethodsDictionary getAllMethodNodesDictionary() {
        var tableSyntaxNodes = xlsModuleSyntaxNodesPerProject.values().stream()
                .flatMap(Collection::stream)
                .map(XlsModuleSyntaxNode::getXlsTableSyntaxNodes)
                .filter(Objects::nonNull)
                .flatMap(Arrays::stream)
                .toArray(TableSyntaxNode[]::new);
        return makeMethodNodesDictionary(tableSyntaxNodes);
    }

    private List<TableSyntaxNode> getAllExecutableTables(TableSyntaxNode[] nodes) {
        return Arrays.stream(nodes)
                .filter(node -> node.getMember() instanceof IOpenMethod)
                .toList();
    }

    /**
     * Tells the compilation of this project to stop.
     *
     * <p>Answered without the model's own lock, which the compilation holds while it runs: the point of asking is
     * that the compilation is long. The module being compiled at this moment is finished and nothing after it is
     * started, so the request returns at once and the compilation ends shortly after.
     *
     * <p>What is already compiled stays readable, and a reader waiting on this compilation is answered with it.
     * The next request to compile the module builds it from the workbook.
     */
    public void cancelCompilation() {
        var dependencyManager = this.webStudioWorkspaceDependencyManager;
        if (dependencyManager == null || !dependencyManager.isActive()) {
            return;
        }
        compilationCancelled = true;
        dependencyManager.cancel();
        endCurrentCompilation();
        var module = this.moduleInfo;
        if (module != null && hasSeveralModules(module.getProject())) {
            // The messages of the linter are of the compilation before: what the project uses now is not known. They
            // are dropped after the cycle ends, which a compilation keeping its messages looks at after it keeps them.
            datatypeUsage.set(Lint.NONE);
        }
        publishStatusChanged();
    }

    /** Ends the compilation now registered without a result: a caller waiting on it is answered at once. */
    private void endCurrentCompilation() {
        compilationInProgress = false;
        currentCompilation.get().future().cancel(false);
    }

    /**
     * Stops the compilation of the project in the background, whichever project it compiles: a compilation asked for
     * next replaces it, and its result would be thrown away. The module it compiles at this moment is finished and
     * kept for the next compilation, and a caller waiting on it is answered at once.
     */
    private void stopBackgroundCompilation() {
        var dependencyManager = this.webStudioWorkspaceDependencyManager;
        if (dependencyManager != null) {
            dependencyManager.stopBackgroundLoads();
        }
        currentCompilation.get().future().cancel(false);
    }

    public void reset(ReloadType reloadType) throws ProjectResolvingException {
        reset(reloadType, moduleInfo);
    }

    public synchronized void reset(ReloadType reloadType, Module moduleToOpen) throws ProjectResolvingException {
        if (reloadType == ReloadType.FORCED) {
            moduleToOpen = studio.getCurrentModule();
        }
        switch (reloadType) {
            case FORCED, RELOAD -> releaseDependencyManager();
            case SINGLE -> dropCompiled(moduleToOpen);
            default -> {
                // nothing compiled is dropped for the other reload types
            }
        }
        setModuleInfo(moduleToOpen, reloadType);
    }

    /**
     * Drops what the session compiled from the workbook of the module, and from every module using it.
     *
     * <p>Nothing is compiled here: each of them is built from its workbook the next time it is asked for. An execution
     * running stops after the case it is running, and that case ends first.
     *
     * <p>The session may hold nothing compiled at all — the module was cleared when its project was closed
     * elsewhere — and then there is nothing to drop.
     *
     * @param module the module to build from its workbook again
     */
    synchronized void dropCompiled(Module module) {
        releasing(() -> {
            if (webStudioWorkspaceDependencyManager != null) {
                webStudioWorkspaceDependencyManager.reset(AbstractDependencyManager.buildResolvedDependency(module));
            }
        });
    }

    /**
     * Runs a test against the whole project, or the module that is open, as compiled now.
     *
     * <p>The test does not hold the session: the editor reads and writes the project while it runs. Letting go of
     * what was compiled stops the test after the case it is running.
     */
    public TestUnitsResults runTest(TestSuite test, boolean currentOpenedModule) {
        return execute(project -> {
            var compiled = currentOpenedModule ? openedModuleCompiledOpenClass.get() : project;
            return runTest(test, compiled.getOpenClassWithErrors());
        });
    }

    /**
     * Runs a test the way {@link #runTest(TestSuite, boolean)} does, as long as it is compiled the way it was read.
     *
     * <p>A test belongs to what was compiled when it was read. Once the project or the open module is compiled
     * again, the test runs nothing.
     *
     * @param compiled what the test was read from: the whole project, or the module that was open
     * @return the results, or {@code null} when it was compiled again since
     */
    public @Nullable TestUnitsResults runTest(TestSuite test, boolean currentOpenedModule, CompiledOpenClass compiled) {
        return execute(project -> isCompiledAsRead(compiled, currentOpenedModule)
                ? runTest(test, compiled.getOpenClassWithErrors())
                : null);
    }

    /**
     * Whether the project, or the module that is open, is still compiled the way it was read: it was not compiled
     * again, and what it was compiled with was not let go of.
     *
     * @param compiled what was read: the whole project, or the module that was open
     */
    public boolean isCompiledAsRead(CompiledOpenClass compiled, boolean currentOpenedModule) {
        var current = currentOpenedModule ? openedModuleCompiledOpenClass.get() : compiledOpenClass.get();
        synchronized (executions) {
            return current == compiled && !released.contains(compiled);
        }
    }

    private TestUnitsResults runTest(TestSuite test, IOpenClass openClass) {
        Integer threads = Props.integer(AdministrationSettings.TEST_RUN_THREAD_COUNT_PROPERTY);
        var isParallel = threads != null && threads > 1;
        return isParallel
                ? test.invokeParallel(testSuiteExecutor, openClass, 1)
                : test.invokeSequentially(openClass, 1);
    }

    /** Work that runs the rules of the project: test cases, a run, a benchmark. */
    @FunctionalInterface
    public interface Execution<T, E extends Exception> {
        T run() throws E;
    }

    /** Work that runs the rules of the project as compiled when it is let start. */
    @FunctionalInterface
    private interface ExecutionOf<T, E extends Exception> {
        T run(@Nullable CompiledOpenClass project) throws E;
    }

    /**
     * Runs rules of the project, as compiled now, outside the session: the editor reads and writes the project while
     * they run.
     *
     * <p>The classes of the project are the context class loader meanwhile. Letting go of what was compiled
     * interrupts the execution and waits for it to return, so it should check the interruption between test cases.
     * An execution asked for while what was compiled is let go of starts once it is, on what is compiled then.
     */
    public <T, E extends Exception> T execute(Execution<T, E> execution) throws E {
        return execute(project -> execution.run());
    }

    private <T, E extends Exception> T execute(ExecutionOf<T, E> execution) throws E {
        var thread = Thread.currentThread();
        var oldClassLoader = thread.getContextClassLoader();
        var project = admit(thread);
        try {
            thread.setContextClassLoader(project == null ? oldClassLoader : project.getClassLoader());
            return execution.run(project);
        } finally {
            thread.setContextClassLoader(oldClassLoader);
            synchronized (executions) {
                executions.remove(thread);
                executions.notifyAll();
            }
        }
    }

    /**
     * Lets an execution start: once no release of what was compiled goes on, the thread is counted among the
     * executions, and the project is read as compiled then.
     *
     * <p>A thread asked to stop meanwhile waits all the same, and stays asked to stop: it runs no case.
     *
     * @return the project as compiled, or {@code null} when nothing is
     */
    @Synchronized("executions")
    private @Nullable CompiledOpenClass admit(Thread thread) {
        var interrupted = awaitExecutions(() -> releases == 0);
        executions.add(thread);
        if (interrupted) {
            thread.interrupt();
        }
        return compiledOpenClass.get();
    }

    /**
     * Lets go of what was compiled once no execution uses it.
     *
     * <p>The executions running are asked to stop, and the release waits for the case each of them is running: a
     * case running on classes let go of fails for no reason of its own. No execution starts until the release has
     * ended. A thread asked to stop meanwhile waits and lets go all the same, and stays asked to stop.
     */
    private void releasing(Runnable release) {
        boolean interrupted;
        synchronized (executions) {
            releases++;
            executions.forEach(Thread::interrupt);
            interrupted = awaitExecutions(executions::isEmpty);
            // A release lets go of what the project and the module open were compiled with, or of a part of it.
            Stream.of(compiledOpenClass.get(), openedModuleCompiledOpenClass.get())
                    .filter(Objects::nonNull)
                    .forEach(released::add);
        }
        try {
            release.run();
        } finally {
            synchronized (executions) {
                releases--;
                executions.notifyAll();
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Waits until the executions are as asked, however often the thread is asked to stop meanwhile: a wait cut short
     * would let an execution run on what is let go of.
     *
     * @return whether the thread was asked to stop, for the caller to keep it so once it is safe
     */
    @SuppressWarnings("java:S2142")
    private boolean awaitExecutions(BooleanSupplier ready) {
        var interrupted = false;
        synchronized (executions) {
            while (!ready.getAsBoolean()) {
                try {
                    executions.wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        return interrupted;
    }

    /**
     * The tables of the given scope, the scopes kept apart: the module first, then the rest of its project,
     * then everything else.
     *
     * <p>Each scope hands its tables over in the order the modules hold them in, so the whole answer reads
     * workbook by workbook and top to bottom within a sheet.
     */
    private synchronized Set<TableSyntaxNode> getSearchScopeData(SearchScope searchScope) {
        return switch (searchScope) {
            case CURRENT_MODULE -> Arrays.stream(getTableSyntaxNodes())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            case CURRENT_PROJECT -> {
                Set<TableSyntaxNode> nodes = studio.getCurrentModule() != null
                        ? getSearchScopeData(SearchScope.CURRENT_MODULE)
                        : new LinkedHashSet<>();
                nodes.addAll(getCurrentProjectTableSyntaxNodes());
                yield nodes;
            }
            case ALL -> {
                Set<TableSyntaxNode> nodes = getSearchScopeData(SearchScope.CURRENT_PROJECT);
                nodes.addAll(getAllTableSyntaxNodes());
                yield nodes;
            }
        };
    }

    /**
     * Lets go of the module and of everything compiled for it.
     *
     * <p>Returns once what was compiled is released, the jars of the project included, so the files of the project
     * can be changed or removed right after it. A compilation on its way changes nothing. An execution running stops
     * after the case it is running, and that case ends first.
     */
    public synchronized void clearModuleInfo() {
        releasing(this::letGoOfModule);
    }

    private void letGoOfModule() {
        this.moduleInfo = null;
        localization.clear();
        datatypeUsage.set(Lint.NONE);
        compiledFiles.set(null);
        projectFilesChanged = false;

        removeListeners(); // prevent memory leak

        OpenClassUtil.release(compiledOpenClass.get());
        compiledOpenClass.set(null);

        releaseDependencyManager();
        xlsModuleSyntaxNode = null;
    }

    /**
     * Lets go of the dependency manager and of everything compiled through it.
     *
     * <p>Waits for the module being compiled at this moment only. The compilation on its way ends without changing
     * this model: its cycle is cancelled, and nothing is compiling until a compilation is asked for again. An execution
     * running stops after the case it is running, and that case ends first.
     */
    private void releaseDependencyManager() {
        releasing(this::letGoOfDependencyManager);
    }

    private void letGoOfDependencyManager() {
        var dependencyManager = webStudioWorkspaceDependencyManager;
        webStudioWorkspaceDependencyManager = null;
        endCurrentCompilation();
        if (dependencyManager != null) {
            dependencyManager.shutdown();
        }
        // Cleared once the manager is shut down: until then a module it finishes still adds its nodes here.
        xlsModuleSyntaxNodesPerProject.clear();
        projectSyntaxNodes.clear();
        // The manager lets go of its modules without a word: the ids of their tables are taken here.
        xlsModuleSyntaxNodes.forEach(tableIdChanges::dropped);
        xlsModuleSyntaxNodes.clear();
    }

    public void setModuleInfo(Module moduleInfo) throws ProjectResolvingException {
        setModuleInfo(moduleInfo, ReloadType.NO);
    }

    /**
     * Whether the two describe the same module of the same project.
     *
     * <p>Compared by what they name rather than by being the same object: the project descriptors are resolved
     * again whenever the workspace is refreshed, so the module a request asks for is a new object every time —
     * and taking it for another module would compile the open one again on every read.
     *
     * <p>Says nothing about the repository the project was read from — two repositories may each hold a project
     * of that name. The session knows which one it is reading and tells them apart itself.
     */
    static boolean isSameModule(Module one, Module other) {
        return one != null && other != null
                && Objects.equals(one.getName(), other.getName())
                && Objects.equals(one.getRulesRootPath(), other.getRulesRootPath())
                && Objects.equals(one.getProject().getName(), other.getProject().getName());
    }

    private void addCompiledDependency(IDependencyLoader dependencyLoader, CompiledDependency compiledDependency) {
        var metaInfo = compiledDependency.getCompiledOpenClass().getOpenClassWithErrors().getMetaInfo();
        if (metaInfo instanceof XlsMetaInfo xlsMetaInfo) {
            var dependencySyntaxNode = xlsMetaInfo.getXlsModuleNode();
            if (dependencySyntaxNode != null) {
                getModuleSyntaxNodesByProject(dependencyLoader.getProject().getName()).add(dependencySyntaxNode);
                if (!(dependencySyntaxNode.getModule() instanceof VirtualSourceCodeModule)) {
                    xlsModuleSyntaxNodes.add(dependencySyntaxNode);
                }
                tableIdChanges.compiled(dependencySyntaxNode);
            }
        }
        if (!dependencyLoader.isProjectLoader()) {
            // A single module within the current cycle just finished — check its calls of msg, re-publish status.
            // The loader is told about the module before it holds it, so the module is named here.
            checkMessageCalls(dependencyLoader, compiledDependency.getCompiledOpenClass());
            publishStatusChanged();
        }
    }

    private void removeCompiledDependency(IDependencyLoader dependencyLoader, CompiledDependency compiledDependency) {
        var metaInfo = compiledDependency.getCompiledOpenClass().getOpenClassWithErrors().getMetaInfo();
        if (metaInfo instanceof XlsMetaInfo xlsMetaInfo) {
            var dependencySyntaxNode = xlsMetaInfo.getXlsModuleNode();
            if (dependencySyntaxNode != null) {
                getModuleSyntaxNodesByProject(dependencyLoader.getProject().getName()).remove(dependencySyntaxNode);
                if (!(dependencySyntaxNode.getModule() instanceof VirtualSourceCodeModule)) {
                    xlsModuleSyntaxNodes.remove(dependencySyntaxNode);
                }
                tableIdChanges.dropped(dependencySyntaxNode);
            }
        }
    }

    private Set<XlsModuleSyntaxNode> getModuleSyntaxNodesByProject(String projectName) {
        return xlsModuleSyntaxNodesPerProject.computeIfAbsent(projectName, e -> ConcurrentHashMap.newKeySet());
    }

    /**
     * Puts the node a compilation of the whole project produced in place of the one before it.
     *
     * <p>A project is compiled again whenever a table of it is written to, and each compilation builds a node
     * of its own from the workbooks as they stood. Unlike a module's node, it belongs to no dependency, so
     * nothing drops it when the project is compiled again. Gathered, they hold every compilation the session
     * has ever run — each with its own parsed workbooks — for as long as the project stays open.
     */
    private void replaceProjectNode(String projectName, @Nullable XlsModuleSyntaxNode node) {
        var nodes = getModuleSyntaxNodesByProject(projectName);
        var previous = node == null ? projectSyntaxNodes.remove(projectName)
                : projectSyntaxNodes.put(projectName, node);
        if (previous != null) {
            nodes.remove(previous);
        }
        if (node != null) {
            nodes.add(node);
        }
    }

    public synchronized void setModuleInfo(@Nullable Module moduleInfo, ReloadType reloadType) throws ProjectResolvingException {
        if (moduleInfo == null || reloadType == ReloadType.NO && isSameModule(this.moduleInfo, moduleInfo)) {
            return;
        }

        // Stopped before anything else, so that it starts no other module while this one is prepared.
        stopBackgroundCompilation();
        var projectFolder = moduleInfo.getProject().getProjectFolder();
        if (reloadType == ReloadType.FORCED) {
            this.moduleInfo = findReloadedModule(projectFolder, moduleInfo);
        } else {
            this.moduleInfo = moduleInfo;
        }
        // Opening another module of a project compiled already compiles nothing of the project again.
        var compiled = compiledFiles.get();
        var anotherProject = compiled == null || !compiled.folder().equals(projectFolder);
        if (anotherProject || reloadType != ReloadType.NO) {
            // The messages of the linter are of another project, or of the files as they were before a write, a restore
            // or another program changed them: they would point at cells that moved. The next check tells them again,
            // at once for a project of one module, once the project compiles for one of several.
            datatypeUsage.set(Lint.NONE);
            compiledFiles.set(ProjectFiles.of(moduleInfo.getProject()));
            projectFilesChanged = false;
        }

        compilationCancelled = false;
        isModified();
        removeListeners(); // prevent memory leak
        xlsModuleSyntaxNode = null;
        // What was compiled belongs to the module being replaced, and the new one is not compiled until the
        // load below returns. Keeping it would report the module as ready from the moment it was asked for.
        openedModuleCompiledOpenClass.set(null);
        datatypeUsageCheckedWithModule = false;
        prepareWorkspaceDependencyManager(moduleInfo.getProject());
        // Read before the module is compiled, which on a large project takes minutes: what the files raise is told
        // while it runs.
        checkLocalization(moduleInfo.getProject());
        publishStatusChanged();
        try {
            var thisModuleCompiledOpenClass = webStudioWorkspaceDependencyManager
                    .loadDependency(AbstractDependencyManager.buildResolvedDependency(moduleInfo))
                    .getCompiledOpenClass();

            xlsModuleSyntaxNode = findXlsModuleSyntaxNode(thisModuleCompiledOpenClass);
            openedModuleCompiledOpenClass.set(thisModuleCompiledOpenClass);
            if (compiledOpenClass.get() == null || !isProjectCompilationCompleted() || ReloadType.NO != reloadType) {
                compiledOpenClass.set(thisModuleCompiledOpenClass);
            }
            // The module is the whole project: what it uses is known as soon as it compiles, and a read right after
            // it tells it without waiting for the compilation of the project
            datatypeUsageCheckedWithModule = !hasSeveralModules(moduleInfo.getProject());
            if (datatypeUsageCheckedWithModule) {
                datatypeUsage.set(checkDatatypeUsage(thisModuleCompiledOpenClass, moduleInfo.getProject()));
            }
            compileProjectOf(moduleInfo, reloadType);
        } catch (Exception | LinkageError e) {
            onCompilationFailed(e);
        }
    }

    /**
     * Compiles the project of the module just compiled in the background, unless it is compiled already and nothing
     * was reloaded. A module compiled alone ends the compilation instead.
     */
    private void compileProjectOf(Module moduleInfo, ReloadType reloadType) {
        if (!moduleInfo.getWebstudioConfiguration().isCompileThisModuleOnly()) {
            ResolvedDependency projectDependency = AbstractDependencyManager
                    .buildResolvedDependency(moduleInfo.getProject());
            if (ReloadType.NO != reloadType || !Objects.equals(projectDependency,
                    projectCompilationCompleted.get())) {
                compileProject(false, false);
            }
        } else {
            this.compilationInProgress = false;
            // Single-module compile already finished synchronously above. Register a fresh
            // completed cycle so external observers see a new identity for this compilation.
            this.currentCompilation.set(RegisteredCompilation.completed());
            publishStatusChanged();
        }
    }

    /**
     * The module as the project descriptor read again from the project folder declares it, or {@code null} if it no
     * longer declares a module of that name.
     */
    private @Nullable Module findReloadedModule(Path projectFolder,
                                                Module moduleInfo) throws ProjectResolvingException {
        var projectDescriptor = resolve(projectFolder);
        for (Module module : projectDescriptor.getModules()) {
            if (moduleInfo.getName().equals(module.getName())) {
                return module;
            }
        }
        return null;
    }

    public void compileProject(boolean sync, boolean prepareWorkspaceDependencyManager) {
        if (compilationCancelled) {
            // The module that was being compiled ended, and the reader asked for no more.
            return;
        }
        final RegisteredCompilation cycle;
        synchronized (this) {
            var projectDescriptor = getProjectDescriptor();
            prepareToCompile(projectDescriptor, prepareWorkspaceDependencyManager);
            stopBackgroundCompilation();
            this.compilationInProgress = true;
            this.projectCompilationCompleted.set(null);
            cycle = new RegisteredCompilation();
            this.currentCompilation.set(cycle);
            // Guarantee a terminal "compilation done" event fires regardless of what happens
            // inside the async callback — whenComplete is invoked synchronously on whichever
            // thread completes the cycle's future.
            cycle.future().whenComplete((ignored, throwable) -> publishStatusChanged());
            ResolvedDependency projectDependency = AbstractDependencyManager.buildResolvedDependency(projectDescriptor);
            this.webStudioWorkspaceDependencyManager.loadDependencyAsync(projectDependency,
                    compiledDependency -> endCompilation(cycle, projectDescriptor, compiledDependency));
        }
        publishStatusChanged();
        if (sync) {
            awaitCompilation(cycle);
        }
    }

    /**
     * Ends a compilation of the project once its modules are loaded. The project is validated, unless the compilation
     * ended while the load was on its way. The cycle ends however the compilation ended, a stop included: a caller
     * waiting on it would otherwise wait for something nothing is going to finish.
     */
    private void endCompilation(RegisteredCompilation cycle,
                                ProjectDescriptor projectDescriptor,
                                CompiledDependency compiledDependency) {
        boolean stopped;
        Throwable failure = null;
        synchronized (this) {
            // The reader stopped it, the model let go of what it compiled, or another compilation took its place.
            // What was built stays as it is — the module they have open above all: validating the project now would go
            // through a dependency manager that answers every module with an interruption, and the empty class it
            // returns would replace both. The project is not marked as compiled through either, because it is not.
            stopped = cycle != currentCompilation.get() || cycle.future().isDone();
            if (!stopped) {
                failure = validateProject(cycle, projectDescriptor);
                this.projectCompilationCompleted.set(compiledDependency.getDependency());
                this.compilationInProgress = false;
            }
        }
        if (stopped) {
            cycle.future().cancel(false);
        } else if (failure != null) {
            cycle.future().completeExceptionally(failure);
        } else {
            cycle.future().complete(null);
        }
    }

    /** Validates the compiled project and checks what it uses, and answers the failure, or {@code null}. */
    private @Nullable Throwable validateProject(RegisteredCompilation cycle, ProjectDescriptor projectDescriptor) {
        try {
            this.compiledOpenClass.set(this.validate(projectDescriptor));
            if (!datatypeUsageCheckedWithModule || hasSeveralModules(projectDescriptor)) {
                // A project of one module was checked once the module compiled, unless its descriptor has more
                // modules since
                setDatatypeUsage(cycle, checkDatatypeUsage(this.compiledOpenClass.get(), projectDescriptor));
            }
            var metaInfo = (XlsMetaInfo) this.compiledOpenClass.get().getOpenClassWithErrors().getMetaInfo();
            replaceProjectNode(projectDescriptor.getName(), metaInfo.getXlsModuleNode());
            return null;
        } catch (Exception | LinkageError e) {
            // What the project used before the failure is no longer known
            datatypeUsage.set(Lint.NONE);
            onCompilationFailed(e);
            return e;
        }
    }

    /**
     * Keeps the messages of the linter that a compilation found, unless the compilation was stopped meanwhile. A stop
     * drops the messages without the lock of the model, so they are dropped whether the stop comes before or after.
     */
    private void setDatatypeUsage(RegisteredCompilation cycle, Lint usage) {
        datatypeUsage.set(usage);
        if (cycle.future().isDone()) {
            // The stop ended the cycle before it dropped the messages: what the project uses is not known
            datatypeUsage.set(Lint.NONE);
        }
    }

    private static void awaitCompilation(RegisteredCompilation cycle) {
        // The cycle ends the compilation however it ends — built, failed, or stopped by the reader. Waiting
        // on the work itself would leave a caller here for good when nothing finishes it.
        try {
            cycle.future().join();
        } catch (CancellationException | CompletionException ended) {
            // What was compiled stays readable; the status is what says how the compilation ended.
        }
    }

    /**
     * Readies the compilation of a project: the dependency manager it compiles with, and the check of its localization
     * files, which runs before any module unless the files of this project were checked already. Called holding the
     * monitor of the model.
     */
    private void prepareToCompile(ProjectDescriptor project, boolean prepareWorkspaceDependencyManager) {
        if (this.webStudioWorkspaceDependencyManager == null || prepareWorkspaceDependencyManager) {
            prepareWorkspaceDependencyManager(project);
        }
        if (!localization.isOf(project.getProjectFolder())) {
            checkLocalization(project);
        }
    }

    /**
     * Checks the localization files of the project again, once they were written, and the calls of {@code msg} of
     * the modules compiled against them.
     *
     * <p>Nothing is compiled again: the rules read the new texts from now on, and the new warnings are published as
     * a status of the project. A model holding no project has nothing to check.
     */
    public void checkLocalizationAgain() {
        var module = this.moduleInfo;
        var dependencyManager = this.webStudioWorkspaceDependencyManager;
        if (module == null || dependencyManager == null) {
            return;
        }
        checkLocalization(module.getProject());
        compiledModules(dependencyManager.getDependencyLoaders())
                .forEach(compiled -> compiled.getMessageSource().reload());
        Stream.of(compiledOpenClass.get(), openedModuleCompiledOpenClass.get())
                .map(ValidationUtils::moduleOf)
                .filter(Objects::nonNull)
                .forEach(compiled -> compiled.getMessageSource().reload());
        publishStatusChanged();
    }

    /** Checks the localization files of the project, then the calls of {@code msg} of what is compiled already. */
    private void checkLocalization(ProjectDescriptor project) {
        var dependencyManager = this.webStudioWorkspaceDependencyManager;
        if (dependencyManager == null) {
            return;
        }
        var loaders = dependencyManager.getDependencyLoaders();
        var projects = loaders.stream()
                .filter(IDependencyLoader::isProjectLoader)
                .map(IDependencyLoader::getProject)
                .toList();
        localization.checkFiles(project, projects, modulesCompiledWith(project, dependencyManager), loaders);
    }

    /**
     * Checks the calls of {@code msg} of a module compiled a moment ago, with those of the modules the compilation of
     * the project has compiled before it, each by the loader that compiles it.
     *
     * @param justLoaded   the loader of the module
     * @param justCompiled what it compiled, which the loader may not hold yet
     */
    private void checkMessageCalls(IDependencyLoader justLoaded, CompiledOpenClass justCompiled) {
        var module = this.moduleInfo;
        var dependencyManager = this.webStudioWorkspaceDependencyManager;
        var compiled = ValidationUtils.moduleOf(justCompiled);
        if (module == null || dependencyManager == null || compiled == null) {
            return;
        }
        localization.checkCalls(justLoaded,
                compiled,
                modulesCompiledWith(module.getProject(), dependencyManager),
                dependencyManager.getDependencyLoaders());
    }

    /** The modules of rules the compilation of a project has compiled so far, by the loaders that compiled them. */
    private static Map<IDependencyLoader, XlsModuleOpenClass> modulesCompiledWith(
            ProjectDescriptor project,
            WebStudioWorkspaceRelatedDependencyManager dependencyManager) {
        var modules = new LinkedHashMap<IDependencyLoader, XlsModuleOpenClass>();
        dependencyManager.findLoadersCompiledWith(project)
                .stream()
                .filter(loader -> !loader.isProjectLoader() && loader.getRefToCompiledDependency() != null)
                .forEach(loader -> putModule(modules,
                        loader,
                        loader.getRefToCompiledDependency().getCompiledOpenClass()));
        return modules;
    }

    /** Puts the module of rules a loader compiled, when it compiled one. */
    private static void putModule(Map<IDependencyLoader, XlsModuleOpenClass> modules,
                                  IDependencyLoader loader,
                                  @Nullable CompiledOpenClass compiled) {
        var module = ValidationUtils.moduleOf(compiled);
        if (module != null) {
            modules.put(loader, module);
        }
    }

    /** The modules of rules the loaders have compiled. */
    private static List<XlsModuleOpenClass> compiledModules(Collection<IDependencyLoader> loaders) {
        return loaders.stream()
                .filter(loader -> !loader.isProjectLoader())
                .map(IDependencyLoader::getRefToCompiledDependency)
                .filter(Objects::nonNull)
                .map(compiled -> ValidationUtils.moduleOf(compiled.getCompiledOpenClass()))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Publishes a {@link ProjectStatusChangedEvent} so external observers (e.g. the
     * WebSocket status publisher) can re-render the project status view. Captures the
     * current project and user name at publish time so the listener doesn't depend on
     * thread-bound context.
     */
    void publishStatusChanged() {
        var publisher = studio.getEventPublisher();
        if (publisher == null) {
            return;
        }
        if (Thread.holdsLock(this)) {
            // Opening a module compiles it while this monitor is held, which on a large project is minutes,
            // and reading the status needs the same monitor — so a hand-off would wait for the very
            // compilation it reports on and deliver everything once it ended. This thread holds the monitor
            // already: what it can read without waiting — how far the compilation has come — is published
            // here, while it is still news. The full status is handed off as well, so it arrives the moment
            // the monitor is free — a compile that publishes nothing afterwards still tells the whole story.
            doPublishStatusChanged(publisher, true);
        }
        // This may run on a compilation worker while the compilation monitor is held (see
        // addCompiledDependency). Publishing inline would acquire this model's monitor via
        // getProject() and deadlock against a foreground setModuleInfo() that holds the model
        // monitor and waits for the compilation monitor. Hand the update off to a dedicated
        // worker so no compilation lock is held while the model status is read and delivered.
        if (!statusUpdateHandedOff.compareAndSet(false, true)) {
            // An update is already on its way and will read the state this change leaves behind.
            return;
        }
        try {
            statusNotifier.execute(() -> {
                statusUpdateHandedOff.set(false);
                doPublishStatusChanged(publisher, false);
            });
        } catch (RejectedExecutionException e) {
            statusUpdateHandedOff.set(false);
            // The model is being torn down (destroy()); a stale status update is safe to drop.
            log.debug("Project status notifier is shut down; skipping status update", e);
        }
    }

    private void doPublishStatusChanged(ApplicationEventPublisher publisher, boolean progressOnly) {
        // The notifier thread has no Spring Security context, and getProject() goes through
        // SecureUserWorkspace, so bind the session's captured Authentication for this call.
        studio.runAsSessionUser(() -> {
            try {
                var project = getProject();
                if (project == null) {
                    return;
                }
                publisher.publishEvent(
                        new ProjectStatusChangedEvent(this, project, studio.getCurrentUsername(), progressOnly));
            } catch (RuntimeException e) {
                log.debug("Failed to publish project status changed event", e);
            }
        });
    }

    private ProjectDescriptor getProjectDescriptor() {
        var project = getProject();
        if (project == null) {
            return moduleInfo.getProject();
        }
        try {
            var localFile = project.getLocalRepository().getRoot().resolve(project.getFolderPath());
            return resolve(localFile);
        } catch (Exception e) {
            // Fail-safe behavior for mock tests where studio.getProjectResolver() is not set.
            return moduleInfo.getProject();
        }
    }

    private void onCompilationFailed(Throwable t) {
        compilationInProgress = false;
        log.error("Failed to load.", t);
        var messages = new LinkedHashSet<OpenLMessage>();
        for (OpenLMessage openLMessage : OpenLMessagesUtils.newErrorMessages(t)) {
            var message = "Cannot load the module: %s".formatted(openLMessage.getSummary());
            messages.add(new OpenLMessage(message, Severity.ERROR));
        }
        compiledOpenClass.set(new CompiledOpenClass(NullOpenClass.the, messages));
        openedModuleCompiledOpenClass.set(new CompiledOpenClass(NullOpenClass.the, messages));
    }

    public boolean isModified() {
        if (moduleInfo == null) {
            return false;
        }
        var modificationTime = moduleLastModified;
        moduleLastModified = Math.max(lastModified(moduleInfo.getRulesPath()),
            businessPropertiesLastModified(moduleInfo.getProject().getProjectFolder()));
        return modificationTime != moduleLastModified;
    }

    /**
     * When the business properties of a project were changed last: the latest time of the folder and of its files.
     * A module is read by them, so it changes with them.
     */
    static long businessPropertiesLastModified(@Nullable Path projectFolder) {
        var folder = projectFolder == null ? null : projectFolder.resolve(BusinessProperties.FOLDER);
        if (folder == null || !Files.isDirectory(folder)) {
            return 0;
        }
        try (var files = Files.walk(folder)) {
            return files.mapToLong(file -> file.toFile().lastModified()).max().orElse(0);
        } catch (IOException | UncheckedIOException e) {
            // Unreadable: taken as changed, so the module is compiled again
            return -1;
        }
    }

    /**
     * When a module was changed last. A module written as a folder changes with any of its Markdown files, while the
     * folder itself keeps its time when a file is rewritten; a folder takes a new time when a file is added to it or
     * removed. A workbook in the folder is a module of its own, and other files are no part of the module.
     */
    static long lastModified(Path module) {
        if (!Files.isDirectory(module)) {
            return module.toFile().lastModified();
        }
        try (var files = Files.walk(module)) {
            return files.filter(file -> Files.isDirectory(file) || FileTypeHelper.isMarkdownFile(file.toString()))
                    .mapToLong(file -> file.toFile().lastModified())
                    .max()
                    .orElse(0);
        } catch (IOException | UncheckedIOException e) {
            // Unreadable: taken as changed, so the module is compiled again
            return -1;
        }
    }

    private CompiledOpenClass validate(ProjectDescriptor projectDescriptor) throws RulesInstantiationException {
        var openApiProjectValidator = new OpenApiProjectValidator();
        return openApiProjectValidator.validate(projectDescriptor, getRulesInstantiationStrategy(projectDescriptor));
    }

    public RulesInstantiationStrategy getRulesInstantiationStrategy(ProjectDescriptor projectDescriptor) {
        List<Module> modules = projectDescriptor.getModules();
        var instantiationStrategy = new SimpleMultiModuleInstantiationStrategy(modules,
                webStudioWorkspaceDependencyManager,
                false);
        Map<String, Object> externalParameters = ProjectExternalDependenciesHelper
                .buildExternalParamsWithProjectDependencies(studio.getExternalProperties(), projectDescriptor);
        instantiationStrategy.setExternalParameters(externalParameters);
        return instantiationStrategy;
    }

    private void prepareWorkspaceDependencyManager(ProjectDescriptor projectDescriptor) {
        // A manager that was told to stop compiles nothing again, and one serving other projects cannot serve this
        // one, so a new compilation gets a new manager. The old one is let go of first: its thread and everything
        // it compiled are held until it is.
        if (webStudioWorkspaceDependencyManager != null && (!webStudioWorkspaceDependencyManager.isActive()
                || !adaptWorkspaceDependencyManager(projectDescriptor))) {
            releaseDependencyManager();
        }
        if (webStudioWorkspaceDependencyManager == null) {
            webStudioWorkspaceDependencyManager = webStudioWorkspaceDependencyManagerFactory
                    .buildDependencyManager(projectDescriptor);
            webStudioWorkspaceDependencyManager.registerOnCompilationCompleteListener(this::addCompiledDependency);
            webStudioWorkspaceDependencyManager.registerOnResetCompleteListener(this::removeCompiledDependency);
            projectCompilationCompleted.set(null);
        }
    }

    /**
     * Makes the active dependency manager serve the project. It stays as it is when it already loads the project,
     * and is expanded when every project it loads belongs to the project's workspace.
     *
     * <p>A project counts as loaded only when it is the very project the workspace of the opened one resolves: two
     * projects of a name, such as two versions of one downloaded from the Maven repository, are different projects.
     *
     * @return whether the manager serves the project now; otherwise it has to be replaced
     */
    private boolean adaptWorkspaceDependencyManager(ProjectDescriptor projectDescriptor) {
        var workspace = webStudioWorkspaceDependencyManagerFactory.workspaceOf(projectDescriptor);
        var loaded = webStudioWorkspaceDependencyManager.getDependencyLoaders()
                .stream()
                .filter(IDependencyLoader::isProjectLoader)
                .map(IDependencyLoader::getProject)
                .toList();
        return switch (reuseOf(loaded, workspace.projects(), projectDescriptor)) {
            case REUSE -> true;
            case EXPAND -> {
                webStudioWorkspaceDependencyManager.expand(workspace);
                yield true;
            }
            case REPLACE -> false;
        };
    }

    /** What is done with a dependency manager to compile a project. */
    enum Reuse {
        /** It loads the project already. */
        REUSE,
        /** Every project it loads belongs to the workspace of the project, which it is expanded with. */
        EXPAND,
        /** It loads another project of a name the workspace has, or one the workspace does not need. */
        REPLACE
    }

    /**
     * What is done with a dependency manager loading the given projects to compile the opened one, whose workspace
     * holds the given projects.
     */
    static Reuse reuseOf(Collection<ProjectDescriptor> loaded,
                         Collection<ProjectDescriptor> workspace,
                         ProjectDescriptor opened) {
        var workspaceByName = new HashMap<String, ProjectDescriptor>();
        workspace.forEach(project -> workspaceByName.putIfAbsent(project.getName(), project));
        var foundOpened = false;
        var allInWorkspace = true;
        for (var project : loaded) {
            var inWorkspace = workspaceByName.get(project.getName());
            if (inWorkspace == null) {
                allInWorkspace = false;
            } else if (!WebStudioWorkspaceDependencyManagerFactory.isSameProject(inWorkspace, project)) {
                // Another project of the name: what is compiled of it is not what the opened project needs
                return Reuse.REPLACE;
            } else if (project.getName().equals(opened.getName())) {
                foundOpened = true;
            }
        }
        if (foundOpened) {
            return Reuse.REUSE;
        }
        return allInWorkspace ? Reuse.EXPAND : Reuse.REPLACE;
    }

    public boolean isCompiledSuccessfully() {
        // Read once: opening another module empties this while a reader is in the middle of the answer.
        var compiled = this.compiledOpenClass.get();
        return compiled != null && isUsable(compiled) && xlsModuleSyntaxNode != null;
    }

    /**
     * Whether the module now open has been compiled, with errors or without.
     *
     * <p>Says only that the compilation of that module is over — a module that failed to compile is compiled
     * too, and what it raised is in the status. Use {@link #isOpenedModuleCompiledSuccessfully()} to ask
     * whether anything can be run against it.
     */
    public boolean isOpenedModuleCompiled() {
        return openedModuleCompiledOpenClass.get() != null;
    }

    public boolean isOpenedModuleCompiledSuccessfully() {
        var compiled = this.openedModuleCompiledOpenClass.get();
        return compiled != null && isUsable(compiled) && xlsModuleSyntaxNode != null;
    }

    /**
     * Whether the module that is open is waiting for the reader to compile it.
     *
     * <p>True only where automatic compilation is switched off and a workbook was written to since it was compiled
     * ({@link #isWrittenSinceCompiled()}): what the compiler says about the module is what it said before that write,
     * and the reader asks for it to be built again when they are ready.
     */
    public boolean isManualCompileNeeded() {
        return !studio.isAutoCompile() && isWrittenSinceCompiled();
    }

    /**
     * The modules compiled for the project open: its own and the modules of the projects it depends on.
     *
     * <p>Answered without taking the lock of the model, as what was compiled may be asked while a module is being
     * compiled.
     */
    public Collection<XlsModuleSyntaxNode> getCompiledModules() {
        return Stream.concat(Stream.ofNullable(xlsModuleSyntaxNode), xlsModuleSyntaxNodes.stream())
                .distinct()
                .toList();
    }

    /**
     * Whether a workbook the session compiled was written to since it was compiled.
     *
     * <p>What the compiler read from such a workbook is what it held before the write: a part the write added, such
     * as a condition inserted into a decision table, is no part of the table the compilation built. Every module
     * compiled for the project open is asked, the modules and the projects it depends on included, since they are
     * compiled into it.
     *
     * <p>A compilation reads its workbooks again, so the answer turns false once every module written to is compiled
     * again, whichever module the reader asked to compile.
     *
     * <p>Answered without taking the lock of the model: the status of a project asks it while a module is being
     * compiled.
     */
    public boolean isWrittenSinceCompiled() {
        return compiledWorkbooks().anyMatch(XlsWorkbookSourceCodeModule::isSavedSinceRead);
    }

    /**
     * Whether the project open was compiled from the workbook, as a module of its own or of a project it depends on.
     *
     * @param workbook the file of the workbook
     */
    public boolean isCompiledFrom(Path workbook) {
        var file = workbook.toAbsolutePath().normalize();
        return compiledWorkbooks().map(XlsWorkbookSourceCodeModule::getSourceFile)
                .filter(Objects::nonNull)
                .anyMatch(source -> source.toPath().toAbsolutePath().normalize().equals(file));
    }

    /** The workbooks of every module compiled for the project open. */
    private Stream<XlsWorkbookSourceCodeModule> compiledWorkbooks() {
        return getCompiledModules().stream()
                .map(XlsModuleSyntaxNode::getWorkbookSyntaxNodes)
                .filter(Objects::nonNull)
                .flatMap(Arrays::stream)
                .map(WorkbookSyntaxNode::getWorkbookSourceCodeModule)
                .filter(Objects::nonNull);
    }

    /**
     * Whether another program changed the files of the project open since the session compiled it.
     *
     * <p>A workbook compiled that changed counts, and so does a change of the files of the project that
     * {@link #checkProjectFiles()} noted: a workbook added or taken away, or a changed descriptor. What the session
     * shows is what the files held before: the reader refreshes the project to see the change, as nothing compiles it
     * again by itself. A save of the session itself is no change. Every module compiled for the project open is
     * asked, the modules of the projects it depends on included.
     *
     * <p>Answered without taking the lock of the model, from the size and the modification time of each workbook, and
     * from what a workbook noted when it was read again.
     */
    public boolean isChangedOnDisk() {
        return projectFilesChanged || compiledWorkbooks().anyMatch(XlsWorkbookSourceCodeModule::isChangedOnDisk);
    }

    /**
     * Notes whether the files of the open project changed since it was compiled.
     *
     * <p>A workbook added to the modules of the project, or one taken away, a Markdown file added to a module folder,
     * and a changed project descriptor are changes: the modules compiled are not the modules the project declares now.
     * The descriptor is read again from the project folder, which costs a read of the folder, so this runs when the
     * repository tells that its files changed, and {@link #isChangedOnDisk()} answers what it noted.
     *
     * <p>A descriptor that cannot be read any more is a change too: compiling the project again tells why.
     */
    public void checkProjectFiles() {
        var compiled = compiledFiles.get();
        if (compiled == null) {
            return;
        }
        ProjectFiles current;
        try {
            current = ProjectFiles.of(resolve(compiled.folder()));
        } catch (ProjectResolvingException | RuntimeException e) {
            log.debug("The project in '{}' cannot be read again.", compiled.folder(), e);
            current = null;
        }
        projectFilesChanged = !compiled.equals(current);
    }

    /**
     * The files of a project its compilation is read from.
     *
     * @param folder     the project folder
     * @param descriptor the size and the modification time of the project descriptor, or {@code null} without one
     * @param workbooks  the workbooks of the modules of the project, and the Markdown files of its module folders
     */
    private record ProjectFiles(Path folder, @Nullable String descriptor, Set<Path> workbooks) {

        static ProjectFiles of(ProjectDescriptor project) {
            var folder = project.getProjectFolder();
            var descriptor = folder.resolve(ProjectDescriptor.FILE_NAME).toFile();
            var stamp = descriptor.isFile() ? descriptor.length() + ":" + descriptor.lastModified() : null;
            var workbooks = project.getModules()
                    .stream()
                    .map(Module::getRulesPath)
                    .filter(Objects::nonNull)
                    .map(path -> path.toAbsolutePath().normalize())
                    .flatMap(ProjectFiles::filesOf)
                    .collect(Collectors.toUnmodifiableSet());
            return new ProjectFiles(folder, stamp, workbooks);
        }

        /** The workbook of a module, or the Markdown files of a module folder; the folder when it cannot be read. */
        private static Stream<Path> filesOf(Path module) {
            if (!Files.isDirectory(module)) {
                return Stream.of(module);
            }
            try {
                return MarkdownFolderModule.markdownFiles(module).stream();
            } catch (UncheckedIOException e) {
                return Stream.of(module);
            }
        }
    }

    /** Whether anything can be run against what was compiled, or the module failed before it had a class. */
    private static boolean isUsable(CompiledOpenClass compiled) {
        var openClass = compiled.getOpenClassWithErrors();
        return openClass != null && !(openClass instanceof NullOpenClass);
    }

    /**
     * Where the edits of a module of this project are kept, or nothing when the model stands outside a workspace or
     * the project is read-only.
     */
    private @Nullable String historyFolderOf(Module module) {
        // A model outside a workspace — a project read straight from disk — keeps no history of its edits, nor does a
        // project nothing edits, as one downloaded from the Maven repository, whose repository id names no folder.
        var workspace = studio.getUserWorkspace();
        var project = getProject();
        if (workspace == null || project == null || project.isReadOnly()) {
            return null;
        }
        var location = workspace.getLocalWorkspace().getLocation();
        return Path.of(location.getPath(), FolderHelper.resolveHistoryFolder(project, module)).toString();
    }

    /** Forgets the messages kept for the localization of a project: they are those of an open project only. */
    public void forgetMessages() {
        localizationCache.clear();
    }

    public void destroy() {
        clearModuleInfo();
        forgetMessages();
        // Discard queued notifications and interrupt any in-flight publish: once the model is
        // torn down, a pending status update is stale and safe to drop (see publishStatusChanged).
        statusNotifier.shutdownNow();
    }

    /**
     * The worker that delivers the status updates of a model, one after another.
     *
     * <p>Its thread ends once it has had nothing to deliver for the given time, and the next update starts another
     * one. A model lives as long as its session does, so an idle session holds no thread.
     */
    static ThreadPoolExecutor statusNotifier(Duration keepAlive) {
        var notifier = new ThreadPoolExecutor(1, 1, keepAlive.toMillis(), TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                Thread.ofPlatform().daemon().name("project-status-notifier").factory());
        notifier.allowCoreThreadTimeOut(true);
        return notifier;
    }

    /**
     * Remove listeners added in {@link #initProjectHistory()}
     */
    private void removeListeners() {
        var workbookNodes = getWorkbookNodes();
        if (workbookNodes != null) {
            for (WorkbookSyntaxNode workbookSyntaxNode : workbookNodes) {
                var sourceCodeModule = workbookSyntaxNode.getWorkbookSourceCodeModule();

                sourceCodeModule.getListeners().removeIf(XlsModificationListener.class::isInstance);
            }
        }
    }

    public boolean isProjectCompilationCompleted() {
        if (moduleInfo != null) {
            ResolvedDependency projectDependency = AbstractDependencyManager
                    .buildResolvedDependency(moduleInfo.getProject());
            return Objects.equals(projectCompilationCompleted.get(), projectDependency);
        }
        return false;
    }

    /** Returns the method belonging to a table URI, or the method itself when it has no dispatched versions. */
    public synchronized @Nullable IOpenMethod getCurrentDispatcherMethod(IOpenMethod method, String uri) {
        return method instanceof OpenMethodDispatcher dispatcher ? getMethodFromDispatcher(dispatcher, uri) : method;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private final class XlsModificationListener implements XlsWorkbookListener {

        private final LocalRepository repository;
        /** Where the history of the workbook is kept, or {@code null} when it keeps none. */
        private final @Nullable String storagePath;

        @Override
        public void beforeSave(XlsWorkbookSourceCodeModule workbookSourceCodeModule) {
            if (storagePath == null) {
                return;
            }
            var sourceFile = workbookSourceCodeModule.getSourceFile();
            ProjectHistoryService.init(storagePath, sourceFile);
            // Another program may have written the file since the history took it: the history keeps that version
            // too, so that the write about to be made can be rolled back to it. A file as the history took it is
            // not read again to tell.
            var stamp = stampOf(sourceFile);
            if (!stamp.equals(keptInHistory.get(sourceFile))) {
                ProjectHistoryService.save(storagePath, sourceFile);
                keptInHistory.put(sourceFile, stamp);
            }
        }

        @Override
        public void afterSave(XlsWorkbookSourceCodeModule workbookSourceCodeModule) {
            isModified();
            var sourceFile = workbookSourceCodeModule.getSourceFile();
            repository.getProjectState(sourceFile.getPath()).notifyModified();
            if (storagePath != null) {
                ProjectHistoryService.save(storagePath, sourceFile);
                keptInHistory.put(sourceFile, stampOf(sourceFile));
            }
        }

        private static String stampOf(File file) {
            return file.length() + ":" + file.lastModified();
        }
    }
}
