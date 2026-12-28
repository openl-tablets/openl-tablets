package org.openl.studio.projects.service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import jakarta.validation.constraints.NotNull;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.acls.model.Permission;
import org.springframework.security.acls.model.Sid;
import org.springframework.stereotype.Service;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.binding.OpenLMessageSource;
import org.openl.rules.calc.SpreadsheetResultBeanPropertyNamingStrategy;
import org.openl.rules.common.ProjectException;
import org.openl.rules.lang.xls.TableSyntaxNodeUtils;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.syntax.TableIds;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.AProjectFolder;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.ChangedOutsideException;
import org.openl.rules.project.abstraction.Comments;
import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.rules.project.abstraction.RepositoryWriteException;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.abstraction.UserWorkspaceProject;
import org.openl.rules.project.impl.local.LockEngineImpl;
import org.openl.rules.project.instantiation.BusinessProperties;
import org.openl.rules.project.instantiation.ReloadType;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ModuleNames;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.model.WebstudioConfiguration;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.project.resolving.ProjectResolvingException;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RepositoryDelegate;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.git.MergeConflictException;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.rest.acl.service.AclRoleAuditor.Place;
import org.openl.rules.rest.compile.OpenLTableLogic;
import org.openl.rules.serialization.ProjectJacksonObjectMapperFactoryBean;
import org.openl.rules.table.GridTableUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.rules.tableeditor.model.CellConstants;
import org.openl.rules.testmethod.ProjectHelper;
import org.openl.rules.ui.ProjectLocalization;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.ui.WorkbookWrites;
import org.openl.rules.webstudio.dependencies.DownloadedProjectRepository;
import org.openl.rules.webstudio.dependencies.WebStudioWorkspaceDependencyManagerFactory;
import org.openl.rules.webstudio.web.CellValueSelector;
import org.openl.rules.webstudio.web.SearchScope;
import org.openl.rules.webstudio.web.TableHeaderSelector;
import org.openl.rules.webstudio.web.TablePropertiesSelector;
import org.openl.rules.webstudio.web.admin.AdministrationSettings;
import org.openl.rules.webstudio.web.admin.RepositoryConfiguration;
import org.openl.rules.webstudio.web.repository.CommentValidator;
import org.openl.rules.workspace.MultiUserWorkspaceManager;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexHealth;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexState;
import org.openl.rules.workspace.lw.LocalWorkspaceManager;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.audit.service.ProjectAuditor;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.exception.PreconditionFailedException;
import org.openl.studio.common.model.PageResponse;
import org.openl.studio.common.projection.FieldNode;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.projects.lock.LockForEditing;
import org.openl.studio.projects.model.BranchScope;
import org.openl.studio.projects.model.CreateBranchModel;
import org.openl.studio.projects.model.DescriptorViewModel;
import org.openl.studio.projects.model.ModuleViewModel;
import org.openl.studio.projects.model.ProjectBranchInfo;
import org.openl.studio.projects.model.ProjectDependencyConflictView;
import org.openl.studio.projects.model.ProjectDependencyViewModel;
import org.openl.studio.projects.model.ProjectInclude;
import org.openl.studio.projects.model.ProjectRepositoryModel;
import org.openl.studio.projects.model.ProjectStatusUpdateModel;
import org.openl.studio.projects.model.ProjectTypeView;
import org.openl.studio.projects.model.ProjectViewModel;
import org.openl.studio.projects.model.PropertyDefinitionView;
import org.openl.studio.projects.model.merge.MergeConflictInfo;
import org.openl.studio.projects.model.project.status.DetailedMessageDescription;
import org.openl.studio.projects.model.project.status.ProjectStatusViewModel;
import org.openl.studio.projects.model.tables.AppendTableView;
import org.openl.studio.projects.model.tables.CopyTableRequest;
import org.openl.studio.projects.model.tables.CreateNewTableRequest;
import org.openl.studio.projects.model.tables.EditableTableView;
import org.openl.studio.projects.model.tables.RawTableSourceAction;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.model.tables.SummaryTableView;
import org.openl.studio.projects.model.tables.TableDetailsView;
import org.openl.studio.projects.model.tables.TableEditorsView;
import org.openl.studio.projects.model.tables.TableFormatResultView;
import org.openl.studio.projects.model.tables.TablePropertiesView;
import org.openl.studio.projects.model.tables.TableProperty;
import org.openl.studio.projects.model.tables.TableRunState;
import org.openl.studio.projects.model.tables.TableSearchScope;
import org.openl.studio.projects.model.tables.TableSort;
import org.openl.studio.projects.model.tables.TableTargetView;
import org.openl.studio.projects.model.tables.TableTestView;
import org.openl.studio.projects.model.tables.TableView;
import org.openl.studio.projects.service.history.ProjectHistoryService;
import org.openl.studio.projects.service.localization.ProjectMessages;
import org.openl.studio.projects.service.merge.ProjectsMergeLauncher;
import org.openl.studio.projects.service.merge.SaveMergeConflictEvent;
import org.openl.studio.projects.service.project.compile.CompilationJobRegistry;
import org.openl.studio.projects.service.project.compile.ModuleCompilationLauncher;
import org.openl.studio.projects.service.project.compile.ProjectHandle;
import org.openl.studio.projects.service.project.status.ProjectStatusMapper;
import org.openl.studio.projects.service.protection.ProtectedBranchBypassService;
import org.openl.studio.projects.service.tables.ExposedTables;
import org.openl.studio.projects.service.tables.GeneratedTables;
import org.openl.studio.projects.service.tables.MarkdownTableFiles;
import org.openl.studio.projects.service.tables.MarkdownTables;
import org.openl.studio.projects.service.tables.OpenLTableUtils;
import org.openl.studio.projects.service.tables.StaleTableIds;
import org.openl.studio.projects.service.tables.SystemPropertiesService;
import org.openl.studio.projects.service.tables.TableCopyService;
import org.openl.studio.projects.service.tables.TableCreatorService;
import org.openl.studio.projects.service.tables.TableDetailsService;
import org.openl.studio.projects.service.tables.TableHeaderNames;
import org.openl.studio.projects.service.tables.TableLayouts;
import org.openl.studio.projects.service.tables.TableModules;
import org.openl.studio.projects.service.tables.TablePropertiesService;
import org.openl.studio.projects.service.tables.TablePropertyText;
import org.openl.studio.projects.service.tables.TableRunStateService;
import org.openl.studio.projects.service.tables.TableStatuses;
import org.openl.studio.projects.service.tables.TableVersionService;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.projects.service.tables.format.ExcelTableFormatter;
import org.openl.studio.projects.service.tables.format.TableRegionLayout;
import org.openl.studio.projects.service.tables.read.EditableTableReader;
import org.openl.studio.projects.service.tables.read.MessageKeys;
import org.openl.studio.projects.service.tables.read.RawTableRead;
import org.openl.studio.projects.service.tables.read.RawTableReader;
import org.openl.studio.projects.service.tables.read.SummaryTableReader;
import org.openl.studio.projects.service.tables.read.TableEditorsReader;
import org.openl.studio.projects.service.tables.write.TableWriter;
import org.openl.studio.projects.service.tables.write.TableWriterExecutor;
import org.openl.studio.projects.service.tables.write.TableWritersFactory;
import org.openl.studio.projects.validator.NewBranchValidator;
import org.openl.studio.projects.validator.ProjectStateValidator;
import org.openl.studio.repositories.model.ProjectRevision;
import org.openl.studio.repositories.model.RepositoryFeatures;
import org.openl.types.IOpenClass;
import org.openl.util.CollectionUtils;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.util.StreamUtils;
import org.openl.util.StringUtils;

/**
 * Implementation of project service for workspace projects.
 *
 * @author Vladyslav Pikus
 */
@Service
@NullMarked
@Slf4j
public class WorkspaceProjectService extends AbstractProjectService<RulesProject> {

    /** The name a table is listed under, ignoring case. */
    private static final Comparator<SummaryTableView> BY_VIEW_NAME =
            Comparator.comparing(view -> view.name, String.CASE_INSENSITIVE_ORDER);

    /** Answered when a project does not declare the module a request names. */
    private static final String NO_SUCH_MODULE = "project.module.identifier.message";
    /** Answered when a table is written into a module the project does not declare, with no path for a new one. */
    private static final String NO_MODULE_FOR_TABLE = "table.module.not-found.message";
    private static final Set<ProjectStatus> ALLOWED_STATUSES = EnumSet.of(ProjectStatus.CLOSED, ProjectStatus.VIEWING);
    /** The mark {@link TableSyntaxNodeUtils} appends to a display name it had to shorten. */
    private static final String SHORTENED_NAME_MARK = "...";
    private static final String COMPILE_STATUS = "compileStatus";
    private static final Comparator<ProjectDependency> DEPENDENCY_NAME_ORDER = Comparator
            .comparing(ProjectDependency::name, String.CASE_INSENSITIVE_ORDER);

    private static final Comparator<Module> MODULES_COMPARATOR = Comparator.comparing(Module::getName,
            Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

    private final OpenedProjectService openedProjectService;
    private final ModuleCompilationLauncher moduleCompilationLauncher;
    private final ProjectStateValidator projectStateValidator;
    private final ProjectDependencyResolver projectDependencyResolver;
    private final SummaryTableReader summaryTableReader;
    private final RawTableReader rawTableReader;
    private final TableEditorsReader tableEditorsReader;
    private final List<EditableTableReader<? extends TableView, ? extends TableView.Builder<?>>> readers;
    private final Function<BranchRepository, NewBranchValidator> newBranchValidatorFactory;
    private final BeanValidationProvider validationProvider;
    private final TableWriterExecutor tableWriterExecutor;
    private final TableCreatorService tableCreatorService;
    private final TableCopyService tableCopyService;
    private final TablePropertiesService tablePropertiesService;
    private final TableRunStateService tableRunStateService;
    private final TableDetailsService tableDetailsService;
    private final TableVersionService tableVersionService;
    private final ProjectMetadataService metadataService;
    private final TableWritersFactory tableWritersFactory;
    private final SystemPropertiesService systemPropertiesService;
    private final ApplicationEventPublisher eventPublisher;
    private final ProjectAuditor auditor;
    private final ProtectedBranchBypassService bypassService;
    private final DetailedMessageDescriptionMapper detailedMessageDescriptionMapper;
    private final LocalWorkspaceManager localWorkspaceManager;
    private final MultiUserWorkspaceManager workspaceManager;
    private final AclProjectsHelper aclProjectsHelper;
    private final ProjectStatusMapper projectStatusMapper;
    private final Environment environment;
    private final ProjectTagsCache projectTagsCache;
    private final ProjectListingContext listingContext;
    private final ObjectFactory<UserWorkspace> userWorkspaceFactory;
    private final UploadFormatting uploadFormatting;
    private final MarkdownTableFiles markdownTableFiles;

    public WorkspaceProjectService(
            @Qualifier("designRepositoryAclService") RepositoryAclService designRepositoryAclService,
            ProjectStateValidator projectStateValidator,
            ProjectDependencyResolver projectDependencyResolver,
            SummaryTableReader summaryTableReader,
            RawTableReader rawTableReader,
            TableEditorsReader tableEditorsReader,
            List<EditableTableReader<? extends TableView, ? extends TableView.Builder<?>>> readers,
            Function<BranchRepository, NewBranchValidator> newBranchValidatorFactory,
            BeanValidationProvider validationProvider,
            TableCreatorService tableCreatorService,
            TableCopyService tableCopyService,
            TablePropertiesService tablePropertiesService,
            TableRunStateService tableRunStateService,
            TableDetailsService tableDetailsService,
            TableVersionService tableVersionService,
            ProjectMetadataService metadataService,
            TableWriterExecutor tableWriterExecutor,
            TableWritersFactory tableWritersFactory,
            SystemPropertiesService systemPropertiesService,
            ApplicationEventPublisher eventPublisher,
            ProjectAuditor auditor,
            ProtectedBranchBypassService bypassService,
            DetailedMessageDescriptionMapper detailedMessageDescriptionMapper,
            LocalWorkspaceManager localWorkspaceManager,
            MultiUserWorkspaceManager workspaceManager,
            AclProjectsHelper aclProjectsHelper,
            ProjectAccessService projectAccessService,
            ProjectStatusMapper projectStatusMapper,
            Environment environment,
            ProjectTagsCache projectTagsCache,
            ProjectListingContext listingContext,
            OpenedProjectService openedProjectService,
            ModuleCompilationLauncher moduleCompilationLauncher,
            ObjectFactory<UserWorkspace> userWorkspaceFactory,
            UploadFormatting uploadFormatting,
            MarkdownTableFiles markdownTableFiles) {
        super(designRepositoryAclService, projectAccessService);
        this.openedProjectService = openedProjectService;
        this.moduleCompilationLauncher = moduleCompilationLauncher;
        this.projectStateValidator = projectStateValidator;
        this.projectDependencyResolver = projectDependencyResolver;
        this.summaryTableReader = summaryTableReader;
        this.rawTableReader = rawTableReader;
        this.tableEditorsReader = tableEditorsReader;
        this.readers = readers;
        this.newBranchValidatorFactory = newBranchValidatorFactory;
        this.validationProvider = validationProvider;
        this.systemPropertiesService = systemPropertiesService;
        this.tableCreatorService = tableCreatorService;
        this.tableCopyService = tableCopyService;
        this.tablePropertiesService = tablePropertiesService;
        this.tableRunStateService = tableRunStateService;
        this.tableDetailsService = tableDetailsService;
        this.tableVersionService = tableVersionService;
        this.metadataService = metadataService;
        this.tableWriterExecutor = tableWriterExecutor;
        this.tableWritersFactory = tableWritersFactory;
        this.uploadFormatting = uploadFormatting;
        this.markdownTableFiles = markdownTableFiles;
        this.eventPublisher = eventPublisher;
        this.auditor = auditor;
        this.bypassService = bypassService;
        this.detailedMessageDescriptionMapper = detailedMessageDescriptionMapper;
        this.localWorkspaceManager = localWorkspaceManager;
        this.workspaceManager = workspaceManager;
        this.aclProjectsHelper = aclProjectsHelper;
        this.projectStatusMapper = projectStatusMapper;
        this.environment = environment;
        this.projectTagsCache = projectTagsCache;
        this.listingContext = listingContext;
        this.userWorkspaceFactory = userWorkspaceFactory;
    }

    /**
     * The workspace of the current user.
     *
     * <p>The workspace lives for the session while this service is a singleton, so it is resolved on each call.
     */
    public UserWorkspace getUserWorkspace() {
        return userWorkspaceFactory.getObject();
    }

    @Lookup
    public WebStudio getWebStudio() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    @Lookup
    public CompilationJobRegistry getCompilationJobRegistry() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    /**
     * The merges of the client. Looked up when needed, because the launcher depends on this service.
     */
    @Lookup
    protected ProjectsMergeLauncher getMergeLauncher() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    /**
     * The strategy naming the properties of a spreadsheet result bean in the currently open project.
     *
     * <p>A project chooses how its spreadsheet steps are named in JSON through its deployment configuration. The run
     * and tests APIs write spreadsheet results the way OpenL Rule Services publishes them, so they follow the same
     * strategy.
     *
     * @return the naming strategy of the project, or {@code null} when the project names steps as they are written
     */
    public @Nullable SpreadsheetResultBeanPropertyNamingStrategy getSpreadsheetResultNamingStrategy() {
        var studio = getWebStudio();
        var namingStrategy = ProjectJacksonObjectMapperFactoryBean.extractPropertyNamingStrategy(
                studio.getCurrentProjectRulesDeploy(),
                studio.getModel().getCompiledOpenClass().getClassLoader());
        return namingStrategy instanceof SpreadsheetResultBeanPropertyNamingStrategy spr ? spr : null;
    }

    public ProjectViewModel getProject(RulesProject project) {
        return getProject(project, List.of());
    }

    public ProjectViewModel getProject(RulesProject project, Collection<ProjectInclude> includes) {
        return getProject(project, includes, new FieldNode());
    }

    /**
     * The project, with only the fields the selection keeps built.
     *
     * <p>The projects using this one are found only when the selection keeps {@code usedBy}: finding them reads
     * the descriptor of every other project. The status is built in full only when the selection keeps the
     * messages or the names of the compiled modules: resolving every message to its table waits for a compilation
     * under way. So a client that asks for the compile state alone, before every call, gets it cheaply.
     *
     * @param selection the fields the answer keeps; an empty selection keeps them all
     */
    public ProjectViewModel getProject(RulesProject project, Collection<ProjectInclude> includes,
                                       FieldNode selection) {
        var normalizedIncludes = ProjectInclude.normalize(includes);
        var builder = mapWorkspaceProjectResponse(project,
                Map.of(),
                normalizedIncludes.contains(ProjectInclude.DESCRIPTOR),
                true,
                selection);
        // One project shown carries its repository: a page tells each repository once, apart from its projects
        builder.repositoryInfo(mapRepositoryInfo(project));
        if (selection.selects("usedBy")) {
            addUsedBy(project, builder);
        }
        if (normalizedIncludes.contains(ProjectInclude.STATUS) && selection.selects(COMPILE_STATUS)) {
            var full = selection.selects(COMPILE_STATUS, "compilation", "messages", "items")
                    || selection.selects(COMPILE_STATUS, "compilation", "modules", "compiledModules");
            builder.compileStatus(full
                    ? withLocalizationChecked(project, projectStatusMapper.map(project))
                    : projectStatusMapper.mapSummary(project));
        }
        return builder.build();
    }

    /**
     * The status listing the messages of a project nobody compiled tells what the check of its localization files
     * finds: the check needs no compilation, so the screen of the messages shows the warnings before the project is
     * compiled. A project without localization files is checked at no cost.
     *
     * <p>The files are checked apart from the messages the session keeps for the screen of the messages, which hold
     * one project: reading the status of another project leaves them as they are.
     */
    private ProjectStatusViewModel withLocalizationChecked(RulesProject project, ProjectStatusViewModel status) {
        if (status.compilation() != null || !project.isOpened()) {
            return status;
        }
        // a folder the session resolves no project in, such as one whose rules.xml was deleted, has nothing to check
        var descriptor = findProjectDescriptor(project);
        if (descriptor == null) {
            return status;
        }
        var folder = descriptor.getProjectFolder();
        if (!Files.isDirectory(folder.resolve(OpenLMessageSource.FOLDER))) {
            return status;
        }
        return projectStatusMapper.withFileChecks(status, checkLocalization(descriptor), folder, true);
    }

    /**
     * The messages of a project as the model keeps them: read once, with those of the projects it depends on, and
     * read again only when a file changed.
     */
    private ProjectMessages localizationMessagesOf(ProjectModel model, ProjectDescriptor descriptor) {
        return model.getLocalizationCache().messagesOf(descriptor, localizationDependenciesOf(descriptor));
    }

    private void addUsedBy(RulesProject project, ProjectViewModel.Builder builder) {
        try {
            projectDependencyResolver.getDependsOnProject(project).stream()
                    .sorted(PROJECT_BUSINESS_NAME_ORDER)
                    .map(this::mapProjectDependency)
                    .map(ProjectDependencyViewModel.Builder::build)
                    .forEach(builder::addUsedBy);
        } catch (Exception e) {
            // used-by is best-effort: resolving it reads every other project's rules.xml, any of which may
            // be malformed and throw unchecked. A broken neighbour must not fail this project's detail view.
            log.warn("Failed to resolve dependent projects for '{}'", project.getName(), e);
        }
    }

    /**
     * A project as its descriptor describes it: the modules {@code rules.xml} declares, and the modules
     * those declarations resolve to once every pattern is replaced by the files it matches.
     *
     * @param modulesDefaulted whether the modules come from the engine's defaults because {@code rules.xml}
     *                         declares none — such modules are not in the file
     */
    private record ResolvedDescriptor(ProjectDescriptor descriptor, List<Module> declaredModules,
                                      boolean modulesDefaulted) {
    }

    /** The modules a project starts from: what it declares, or the defaults when it declares none. */
    private record DeclaredModules(List<Module> modules, boolean defaulted) {
    }

    private Optional<ResolvedDescriptor> resolveProjectDescriptor(RulesProject project) {
        var localDescriptor = resolveLocalProjectDescriptor(project);
        if (localDescriptor.isEmpty()) {
            // Nothing in the local workspace to read: the repository is the only source.
            return resolveRepositoryProjectDescriptor(project);
        }
        if (!hasMissingData(localDescriptor.get().descriptor())) {
            // The local workspace already answers the whole descriptor, so reading the repository
            // (its rules.xml and its full file listing) would only re-supply fields already present.
            return localDescriptor;
        }
        return resolveRepositoryProjectDescriptor(project)
                .map(repositoryDescriptor -> fillMissingDescriptorData(localDescriptor.get(), repositoryDescriptor))
                .or(() -> localDescriptor);
    }

    /**
     * Resolves the project descriptor from the local workspace without opening the project.
     *
     * <p>The resolver matches the legacy Editor behavior: a project may have modules even when they are
     * generated from Excel files instead of being declared directly in {@code rules.xml}.
     *
     * <p>No module is found in a file the repository ignores, such as a workbook in the output folder of a build:
     * such a workbook is not compiled as a module either.
     */
    private Optional<ResolvedDescriptor> resolveLocalProjectDescriptor(RulesProject project) {
        try {
            var repository = project.getLocalRepository();
            var folder = repository.getRoot().resolve(project.getFolderPath());
            var descriptor = ProjectResolver.getInstance().resolve(folder, repository::ignores);
            if (descriptor == null) {
                return Optional.empty();
            }
            descriptor.getModules().sort(MODULES_COMPARATOR);
            var declared = readDeclaredModules(folder);
            return Optional.of(new ResolvedDescriptor(descriptor, declared.modules(), declared.defaulted()));
        } catch (Exception e) {
            log.debug("Failed to resolve local project descriptor for '{}'", project.getName(), e);
            return Optional.empty();
        }
    }

    /**
     * The modules {@code rules.xml} declares, read from the file itself.
     *
     * <p>The resolver answers with the modules the project resolved to, where a pattern is already
     * replaced by the files it matched — a pattern that matched nothing leaves no trace there at all.
     * The declarations are read separately so the screen can show them as they are written.
     */
    private static DeclaredModules readDeclaredModules(Path projectFolder) {
        var descriptorFile = projectFolder.resolve(ProjectDescriptor.FILE_NAME);
        if (!Files.isRegularFile(descriptorFile)) {
            return new DeclaredModules(List.of(), false);
        }
        try (var content = Files.newInputStream(descriptorFile)) {
            var descriptor = ProjectDescriptor.read(content);
            return descriptor == null ? new DeclaredModules(List.of(), false)
                    : declaredOrDefaultModules(descriptor.getModules());
        } catch (Exception e) {
            log.debug("Failed to read the declared modules of '{}'", descriptorFile, e);
            return new DeclaredModules(List.of(), false);
        }
    }

    private Optional<ResolvedDescriptor> resolveRepositoryProjectDescriptor(RulesProject project) {
        try {
            var repositoryDescriptor = readRepositoryProjectDescriptor(project);
            var descriptor = repositoryDescriptor.orElseGet(() -> createSimpleRepositoryDescriptor(project));
            var declared = repositoryDescriptor.isPresent()
                    ? declaredOrDefaultModules(descriptor.getModules())
                    : new DeclaredModules(List.of(), false);
            var files = listRepositoryProjectFiles(project);
            descriptor.setModules(expandRepositoryModules(descriptor,
                    project.getFolderPath(),
                    declared.modules(),
                    files,
                    repositoryDescriptor.isPresent()));
            descriptor.getModules().sort(MODULES_COMPARATOR);
            return Optional.of(new ResolvedDescriptor(descriptor, declared.modules(), declared.defaulted()));
        } catch (IOException e) {
            log.warn("Failed to resolve repository project descriptor for '{}'", project.getName(), e);
        }
        return Optional.empty();
    }

    /**
     * The modules a project starts from. A project that declares none of its own takes the modules every
     * project has by default; those defaults are not in the file, and are flagged as such.
     */
    private static DeclaredModules declaredOrDefaultModules(List<Module> declared) {
        return declared.isEmpty() ? new DeclaredModules(ProjectDescriptor.defaultModules(), true)
                : new DeclaredModules(List.copyOf(declared), false);
    }

    private Optional<ProjectDescriptor> readRepositoryProjectDescriptor(RulesProject project) throws IOException {
        try (var content = readProjectDescriptorFile(project)) {
            if (content == null) {
                return Optional.empty();
            }
            var descriptor = ProjectDescriptor.read(content);
            if (descriptor != null && StringUtils.isBlank(descriptor.getName())) {
                descriptor.setName(project.getBusinessName());
            }
            return Optional.ofNullable(descriptor);
        }
    }

    /**
     * The {@code rules.xml} of the project, or {@code null} when it has none.
     *
     * <p>A repository without folder support keeps a project as a single archive and answers no request
     * for a file inside it, so the descriptor is taken from the project artefacts, which unpack it.
     */
    private static @Nullable InputStream readProjectDescriptorFile(RulesProject project) throws IOException {
        if (!project.getRepository().supports().folders()) {
            return readArtefactContent(project, ProjectDescriptor.FILE_NAME);
        }
        var descriptorPath = projectRepositoryPath(project.getFolderPath(), ProjectDescriptor.FILE_NAME);
        var repository = project.getRepository();
        var fileData = project.isHistoric()
                ? repository.checkHistory(descriptorPath, project.getHistoryVersion())
                : repository.check(descriptorPath);
        if (fileData == null) {
            return null;
        }
        var item = project.isHistoric()
                ? repository.readHistory(descriptorPath, project.getHistoryVersion())
                : repository.read(descriptorPath);
        return item == null ? null : item.getStream();
    }

    /** The content of a file of the project, or {@code null} when the project holds no such file. */
    private static @Nullable InputStream readArtefactContent(RulesProject project, String name) throws IOException {
        if (!project.hasArtefact(name)) {
            return null;
        }
        try {
            return project.getArtefact(name) instanceof AProjectResource file ? file.getContent() : null;
        } catch (ProjectException e) {
            throw new IOException(e);
        }
    }

    private static ProjectDescriptor createSimpleRepositoryDescriptor(RulesProject project) {
        var descriptor = new ProjectDescriptor();
        descriptor.setName(project.getBusinessName());
        return descriptor;
    }

    /**
     * The files the project is made of, as the repository stores them.
     *
     * <p>A repository without folder support keeps a project as a single archive and answers no per-file
     * listing at all, so its files are read through the project artefacts, which unpack it.
     */
    private static List<FileData> listRepositoryProjectFiles(RulesProject project) throws IOException {
        var repository = project.getRepository();
        if (!repository.supports().folders()) {
            return listArtefactFiles(project);
        }
        var path = projectRepositoryPath(project.getFolderPath(), "");
        return project.isHistoric()
                ? repository.listFiles(path, project.getHistoryVersion())
                : repository.list(path);
    }

    /** Every file of the folder and of the folders inside it, at the revision the project is opened on. */
    private static List<FileData> listArtefactFiles(AProjectFolder folder) {
        var files = new ArrayList<FileData>();
        for (var artefact : folder.getArtefacts()) {
            if (artefact instanceof AProjectFolder nested) {
                files.addAll(listArtefactFiles(nested));
            } else {
                files.add(artefact.getFileData());
            }
        }
        return files;
    }

    private static List<Module> expandRepositoryModules(ProjectDescriptor descriptor,
                                                        String projectPath,
                                                        List<Module> readModules,
                                                        List<FileData> files,
                                                        boolean hasProjectDescriptor) {
        var modules = new ArrayList<Module>(readModules.size());
        // The modules named after their files, which the engine names apart when they share a name
        var namedByTheEngine = Collections.<Module>newSetFromMap(new IdentityHashMap<>());
        for (var module : readModules) {
            if (!module.isModuleWithWildcard()) {
                if (StringUtils.isBlank(module.getName())) {
                    namedByTheEngine.add(module);
                }
                normalizeRepositoryModule(descriptor, module);
                modules.add(module);
            }
        }

        for (var module : readModules) {
            if (module.isModuleWithWildcard()) {
                addWildcardModules(descriptor, projectPath, module, files, modules);
            }
        }

        if (!hasProjectDescriptor) {
            addSimpleRepositoryModules(descriptor, projectPath, files, modules);
        }
        modules.stream()
                .filter(module -> module.getWildcardRulesRootPath() != null || !hasProjectDescriptor)
                .forEach(namedByTheEngine::add);
        ModuleNames.nameApart(modules, namedByTheEngine::contains);
        return modules;
    }

    /** Adds a module for every file the wildcard module matches that no module reads yet. */
    private static void addWildcardModules(ProjectDescriptor descriptor,
                                           String projectPath,
                                           Module wildcard,
                                           List<FileData> files,
                                           List<Module> modules) {
        for (var file : files) {
            var relativePath = relativeProjectFilePath(projectPath, file);
            // A project kept as an archive is not filtered by the ignored paths: the engine rule applies.
            if (!FileTypeHelper.isLockFile(FileUtils.getName(relativePath))
                    && FileUtils.pathMatches(wildcard.getRulesRootPath(), relativePath)
                    && modules.stream()
                            .noneMatch(existing -> Objects.equals(existing.getRulesRootPath(), relativePath))) {
                modules.add(createRepositoryModule(descriptor, wildcard, relativePath));
            }
        }
    }

        private static void normalizeRepositoryModule(ProjectDescriptor descriptor, Module module) {
        module.setProject(descriptor);
        if (StringUtils.isBlank(module.getName()) && StringUtils.isNotBlank(module.getRulesRootPath())) {
            module.setName(FileUtils.getBaseName(module.getRulesRootPath()));
        }
    }

    private static Module createRepositoryModule(ProjectDescriptor descriptor, Module source, String relativePath) {
        var module = new Module();
        module.setProject(descriptor);
        module.setRulesRootPath(relativePath);
        module.setName(FileUtils.getBaseName(relativePath));
        module.setMethodFilter(source.getMethodFilter());
        module.setWildcardRulesRootPath(source.getRulesRootPath());
        if (source.getWebstudioConfiguration() != null) {
            var webstudioConfiguration = new WebstudioConfiguration();
            webstudioConfiguration
                    .setCompileThisModuleOnly(source.getWebstudioConfiguration().isCompileThisModuleOnly());
            module.setWebstudioConfiguration(webstudioConfiguration);
        }
        return module;
    }

    private static void addSimpleRepositoryModules(ProjectDescriptor descriptor,
                                                   String projectPath,
                                                   List<FileData> files,
                                                   List<Module> modules) {
        for (var file : files) {
            var relativePath = relativeProjectFilePath(projectPath, file);
            if (ProjectDiscovery.isRootWorkbook(relativePath)) {
                var module = new Module();
                module.setProject(descriptor);
                module.setRulesRootPath(relativePath);
                module.setName(FileUtils.getBaseName(relativePath));
                modules.add(module);
            }
        }
    }

    private static String relativeProjectFilePath(String projectPath, FileData file) {
        var prefix = projectRepositoryPath(projectPath, "");
        var filePath = file.getName().replace('\\', '/');
        return filePath.startsWith(prefix) ? filePath.substring(prefix.length()) : filePath;
    }

    private static String projectRepositoryPath(@Nullable String projectPath, String relativePath) {
        var normalizedProjectPath = projectPath == null ? "" : projectPath.replace('\\', '/');
        if (relativePath.isBlank()) {
            return normalizedProjectPath.isEmpty() || normalizedProjectPath.endsWith("/")
                    ? normalizedProjectPath
                    : normalizedProjectPath + "/";
        }
        if (normalizedProjectPath.isEmpty()) {
            return relativePath;
        }
        return normalizedProjectPath.endsWith("/")
                ? normalizedProjectPath + relativePath
                : normalizedProjectPath + "/" + relativePath;
    }

    /**
     * Tells whether the repository descriptor could still add anything to a locally resolved one.
     *
     * <p>Checks the very fields {@link #fillMissingDescriptorData} copies over: the comment, the modules,
     * the properties-file-name patterns, and the exposed methods. When the local workspace supplies all of
     * them, reading the repository is pure overhead and is skipped.
     */
    // package-private static for testing
    static boolean hasMissingData(ProjectDescriptor descriptor) {
        return commentMissing(descriptor)
                || modulesMissing(descriptor)
                || propertiesPatternsMissing(descriptor)
                || exposedMethodsMissing(descriptor);
    }

    private static boolean commentMissing(ProjectDescriptor d) {
        return d.getComment() == null;
    }

    private static boolean modulesMissing(ProjectDescriptor d) {
        return d.getModules().isEmpty();
    }

    private static boolean propertiesPatternsMissing(ProjectDescriptor d) {
        return d.getPropertiesFileNamePatterns() == null || d.getPropertiesFileNamePatterns().length == 0;
    }

    private static boolean exposedMethodsMissing(ProjectDescriptor d) {
        return d.getExposedMethods() == null;
    }

    private ResolvedDescriptor fillMissingDescriptorData(ResolvedDescriptor target, ResolvedDescriptor fallback) {
        var descriptor = target.descriptor();
        var source = fallback.descriptor();
        if (commentMissing(descriptor)) {
            descriptor.setComment(source.getComment());
        }
        var declaredModules = target.declaredModules();
        var modulesDefaulted = target.modulesDefaulted();
        if (modulesMissing(descriptor)) {
            descriptor.getModules().addAll(source.getModules());
            declaredModules = fallback.declaredModules();
            modulesDefaulted = fallback.modulesDefaulted();
        }
        if (propertiesPatternsMissing(descriptor)) {
            descriptor.setPropertiesFileNamePatterns(source.getPropertiesFileNamePatterns());
        }
        if (exposedMethodsMissing(descriptor)) {
            descriptor.setExposedMethods(source.getExposedMethods());
        }
        return new ResolvedDescriptor(descriptor, declaredModules, modulesDefaulted);
    }

    /**
     * The parts of the descriptor the UI cannot work out from {@code rules.xml} itself: the modules a
     * wildcard resolves to, and the source path entries, each flagged when it is the engine's default.
     * Everything else in the descriptor the UI reads from the file directly.
     */
    private DescriptorViewModel mapDescriptor(ResolvedDescriptor resolved) {
        var descriptor = resolved.descriptor();
        var classpath = descriptor.getClasspath();
        var sourcesDefault = classpath == null || classpath.isEmpty();
        return DescriptorViewModel.builder()
                .modules(ProjectModules.map(resolved.declaredModules(), descriptor.getModules()))
                .modulesDefault(resolved.modulesDefaulted())
                .sources(sourcesDefault ? ProjectDescriptor.defaultClasspath() : List.copyOf(classpath))
                .sourcesDefault(sourcesDefault)
                .build();
    }

    @Override
    protected ProjectViewModel.Builder mapProjectResponse(RulesProject src,
                                                          ProjectCriteriaQuery query,
                                                          Map<AProject, ProjectStatus> statuses) {
        // Only the pom.xml of an opened project gives coordinates: a closed one would be read for every row
        var builder = mapWorkspaceProjectResponse(src, statuses, query.includeDescriptor(), false,
                query.selection());
        if (query.includeStatus() && query.selection().selects(COMPILE_STATUS)) {
            // A row shows the compile state and the message counts only: the summary skips resolving every
            // message to its table, the dominant cost on large projects.
            builder.compileStatus(projectStatusMapper.mapSummary(src));
        }
        return builder;
    }

    /**
     * Maps a project of the workspace. The dependencies and the libraries are read only when the selection keeps
     * them: they read the descriptor of the project, and the dependencies the pom.xml of every project they reach.
     *
     * @param everyPom whether the pom.xml of a closed project gives coordinates too, as one project shown does
     */
    private ProjectViewModel.Builder mapWorkspaceProjectResponse(RulesProject src,
                                                                 Map<AProject, ProjectStatus> statuses,
                                                                 boolean includeDescriptor,
                                                                 boolean everyPom,
                                                                 FieldNode selection) {
        var dependencies = selection.selects("dependencies")
                ? projectDependencyResolver.getDependencies(src, everyPom)
                : List.<ProjectDependency>of();
        var builder = super.mapProjectResponse(src, statuses);
        builder.branchProtected(src.isBranchProtected());
        builder.branchDefault(src.isBranchDefault());
        builder.inDefaultBranch(src.isInDefaultBranch());
        var outside = src.getOutsideDefaultBranch();
        if (outside != null) {
            // What a project outside the main branch is marked with names that branch, the one it is missing from.
            builder.defaultBranch(outside.defaultBranch());
            builder.removedFromDefaultBranch(outside.removed());
        }
        builder.overwritesNewerRevision(src.isReadingOtherVersion());
        builder.readOnly(src.isReadOnly());
        // The projects a dependency compiles with, by name: the opened ones, whatever their repository and branch
        Set<String> opened = dependencies.isEmpty() || !isMavenEnabled()
                ? null
                : listingContext.openedProjectNames(this::openedProjectNames);
        dependencies.stream()
                .sorted(DEPENDENCY_NAME_ORDER)
                .map(dependency -> mapProjectDependency(dependency, opened))
                .map(ProjectDependencyViewModel.Builder::build)
                .forEach(builder::addDependency);
        if (selection.selects("libraries")) {
            builder.libraries(projectDependencyResolver.getLibraries(src));
        }
        if (includeDescriptor) {
            resolveProjectDescriptor(src).ifPresent(descriptor -> builder.descriptor(mapDescriptor(descriptor)));
        }
        return builder;
    }

    /**
     * Maps a declared dependency. A dependency the workspace has no project for carries its name and the
     * mark that it is missing, so the screen can show what {@code rules.xml} asks for and cannot find.
     *
     * <p>A dependency naming Maven coordinates compiles with the archive downloaded from the Maven repository while
     * the user has the project closed, or the workspace has none: it is marked so, and is not missing.
     */
    private ProjectDependencyViewModel.Builder mapProjectDependency(ProjectDependency dependency,
                                                                    @Nullable Set<String> opened) {
        var project = dependency.project();
        // The project of the name opened is what every dependency of the name compiles with: no version is left out
        var archives = opened != null && !opened.contains(dependency.name());
        var fromMaven = archives && dependency.mavenArtifact() != null;
        var builder = project == null
                ? ProjectDependencyViewModel.builder().name(dependency.name()).missing(!fromMaven)
                : mapProjectDependency(project).name(dependency.name());
        return builder.transitive(dependency.transitive())
                .mavenArtifact(dependency.mavenArtifact())
                .maven(fromMaven)
                .conflicts(archives ? dependency.conflicts()
                        .stream()
                        .map(conflict -> new ProjectDependencyConflictView(conflict.requestedBy(),
                                conflict.mavenArtifact()))
                        .toList() : List.of());
    }

    /** Whether OpenL Studio downloads the dependencies rules.xml names by Maven coordinates. */
    private boolean isMavenEnabled() {
        var resolver = getWebStudio().getMavenDependencyResolver();
        return resolver != null && resolver.isEnabled();
    }

    /** The names of the projects opened in the session, which the dependencies of those names compile with. */
    private Set<String> openedProjectNames() {
        return getWebStudio().getAllProjects()
                .stream()
                .map(ProjectDescriptor::getName)
                .collect(Collectors.toSet());
    }

    private ProjectDependencyViewModel.Builder mapProjectDependency(RulesProject src) {
        var repository = src.getRepository();
        var builder = ProjectDependencyViewModel.builder().name(src.getBusinessName())
                .id(src.getProjectId())
                .repository(repository.getId());
        builder.status(src.getStatus()).branch(src.getBranch());
        builder.branchProtected(src.isBranchProtected()).branchDefault(src.isBranchDefault());
        return builder;
    }

    /**
     * The repositories the projects of a page are stored in, each read once, unless the fields kept leave out
     * {@code repositoryInfo}. A local project has none.
     */
    @Override
    protected Map<String, ProjectRepositoryModel> repositoriesOf(List<RulesProject> projects,
                                                                 ProjectCriteriaQuery query) {
        var repositories = new TreeMap<String, ProjectRepositoryModel>();
        if (query.selection().selects("repositoryInfo")) {
            projects.forEach(project -> repositories.computeIfAbsent(project.getRepository().getId(),
                    id -> mapRepositoryInfo(project)));
        }
        return repositories;
    }

    // The cheaper cached lookup waits for the workspace cache invalidation to be fixed.
    @SuppressWarnings("java:S1134")
    @Override
    protected Stream<RulesProject> getProjects0(ProjectCriteriaQuery query) {
        var workspace = getUserWorkspace();
        if (query.hasRepositoryFilter() && !query.localRepositorySelected()) {
            return query.designRepositoryIds().stream()
                    .map(workspace::getProjects)
                    .flatMap(Collection::stream);
        }
        // FIXME: the no-arg getProjects() force-refreshes the whole user workspace (rebuilds all ~160 RulesProject
        //  instances on every request — the dominant cost of the list and its facet-count scan). getProjects(false)
        //  is far cheaper but serves stale cross-session state (deleted repos still listed, fresh ACL grants stay
        //  invisible), so it is reverted until workspace-cache invalidation is fixed.
        return workspace.getProjects().stream();
    }

    @Override
    protected Optional<ProjectStatus> statusOf(AProject project) {
        return project instanceof UserWorkspaceProject workspaceProject
                ? Optional.ofNullable(workspaceProject.getStatus())
                : Optional.empty();
    }

    @Override
    protected Map<String, String> tagsOf(RulesProject project) {
        // The tags.properties file is the source of truth: whatever it names is what the project carries,
        // whether or not an administrator configured the type. The catalog only offers suggestions.
        return projectTagsCache.getTags(project);
    }

    @Override
    protected Predicate<AProject> buildStatusFilterCriteria(ProjectCriteriaQuery query,
                                                            Map<AProject, ProjectStatus> statuses) {
        if (query.hasStatusFilter()) {
            // Reuse the status already resolved into the map rather than calling uncached getStatus() again.
            return project -> query.statuses().contains(statuses.get(project));
        }
        return super.buildStatusFilterCriteria(query, statuses);
    }

    @Override
    protected Predicate<AProject> buildFilterCriteria(ProjectCriteriaQuery query) {
        Predicate<AProject> filter = super.buildFilterCriteria(query);

        if (query.hasRepositoryFilter()) {
            var repositoryIds = Set.copyOf(query.designRepositoryIds());
            filter = filter.and(project -> repositoryIds.contains(project.getRepository().getId())
                    || query.localRepositorySelected() && statusOf(project).orElse(null) == ProjectStatus.LOCAL);
        }

        if (query.dependsOn() != null) {
            filter = filter.and(project -> {
                var rulesProject = (RulesProject) project;
                var dependencies = projectDependencyResolver.getProjectDependencies(rulesProject);
                return dependencies.stream().anyMatch(dependency -> {
                    var dependencyId = dependency.getProjectId();
                    return dependencyId.equals(query.dependsOn());
                });
            });
        }

        return filter;
    }

    @Override
    protected Stream<String> branchNamesOf(AProject project) {
        return project instanceof RulesProject rulesProject && rulesProject.isSupportsBranches()
                ? projectBranches(rulesProject).stream()
                : super.branchNamesOf(project);
    }

    @Override
    protected Map<String, IndexHealth> projectIndexHealth() {
        var designRepository = getUserWorkspace().getDesignTimeRepository();
        return designRepository.getRepositories()
                .stream()
                .flatMap(repository -> designRepository.getProjectIndexHealth(repository.getId())
                        .stream()
                        .filter(health -> health.state() != IndexState.READY)
                        .map(health -> Map.entry(repository.getId(), health)))
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (left, right) -> left,
                        LinkedHashMap::new));
    }

    public void updateProjectStatus(RulesProject project, ProjectStatusUpdateModel model) throws ProjectException {
        if (model.status() != null && !ALLOWED_STATUSES.contains(model.status())) {
            throw new BadRequestException("invalid.project.status.message");
        }
        if (project.isModified() && shouldSave(model)) {
            save(project, model);
        }
        if (model.status() == ProjectStatus.VIEWING) {
            if (!project.isOpened() || StringUtils.isNotBlank(model.branch()) || StringUtils.isNotBlank(model.revision())) {
                open(project, Boolean.TRUE.equals(model.openDependencies()), model);
            } else if (Boolean.TRUE.equals(model.openDependencies())) {
                // The project is open already, so only its dependencies are left to open.
                requireGranted(project, BasePermission.READ);
                openAllDependencies(project, moveDependenciesToBranchOf(project, model));
            }
        } else {
            closeOrSwitchBranch(project, model);
        }
    }

    /**
     * Closes the project when the model asks for it, switching it to the requested branch first, or else switches
     * it to the requested branch.
     *
     * <p>A switch of an open project without a close takes its dependencies to the new branch too when the model
     * asks for it. A closed project is not compiled, so its dependencies stay where they are until it is opened.
     * Closing never moves them.
     */
    private void closeOrSwitchBranch(RulesProject project, ProjectStatusUpdateModel model) throws ProjectException {
        var closeRequested = model.status() == ProjectStatus.CLOSED && project.getStatus() != ProjectStatus.CLOSED;
        if (closeRequested && StringUtils.isNotBlank(model.branch())) {
            switchToBranch(project, model.branch(), Boolean.TRUE.equals(model.discardChanges()));
        }
        if (closeRequested) {
            close(project, Boolean.TRUE.equals(model.discardChanges()));
        }
        if (!closeRequested && StringUtils.isNotBlank(model.branch())) {
            switchToBranch(project, model.branch(), Boolean.TRUE.equals(model.discardChanges()));
            if (project.isOpened()) {
                moveDependenciesToBranchOf(project, model);
            }
        }
    }

    private static boolean shouldSave(ProjectStatusUpdateModel model) {
        return Boolean.TRUE.equals(model.save()) || model.comment() != null;
    }

    /**
     * Forcibly release the lock held on a project. Releasing the lock of another user is recorded in the audit log;
     * releasing one's own is not.
     *
     * @param project locked project to unlock
     */
    public void unlockProject(RulesProject project) {
        requireGranted(project, BasePermission.ADMINISTRATION);
        var lock = project.getLockInfo();
        project.forceUnlock();
        if (lock.isLocked() && !project.isLockedByMe(lock)) {
            auditor.unlocked(project, lock.getLockedBy());
        }
    }

    /**
     * Save project
     *
     * <p>A project of a repository with branches is saved once the project index publishes the saved revision, so
     * the next read of the project sees it. When the index does not publish it in time, the saved revision stays
     * committed and the save reports incomplete indexing. The save is recorded in the audit log either way.
     *
     * @param model   project status update model
     * @throws ProjectException if failed to save project
     * @throws ConflictException if the project index did not publish the saved revision in time
     */
    public void save(RulesProject project, ProjectStatusUpdateModel model) throws ProjectException {
        if (!project.isModified()) {
            return;
        }
        if (!projectStateValidator.canSave(project)) {
            throw new ConflictException("project.save.conflict.message");
        }
        requireGranted(project, BasePermission.WRITE);
        requireStaysProject(project);
        var comment = resolveSaveComment(project, StringUtils.trimToNull(model.comment()));
        validateComment(project, comment);
        project.getFileData().setComment(comment);
        commit(project);
        auditor.saved(project, comment, null);
        // The next read of the project is served from the index, which must hold the saved revision by then.
        var indexPublished = !project.isSupportsBranches()
                || refreshProjectIndex(project.getDesignRepository(), project.getBranch());
        publishStateChanged(project);
        if (!indexPublished) {
            throw new ConflictException("project.indexing.incomplete.message");
        }
    }

    /**
     * Tells the WebSocket layer that a project of the current user's workspace changed state, so the
     * user's open screens can re-read what they show. Fired only after the action succeeded, and never
     * fails the action itself: a notification is advisory.
     */
    private void publishStateChanged(RulesProject project) {
        try {
            var userName = getUserWorkspace().getUser().getUserName();
            eventPublisher.publishEvent(new ProjectStateChangedEvent(project, userName));
        } catch (RuntimeException e) {
            log.warn("Failed to publish a state change of project '{}'.", project.getBusinessName(), e);
        }
    }

    private @Nullable String resolveSaveComment(RulesProject project, @Nullable String comment) {
        if (!project.getDesignRepository().supports().comments()) {
            return null;
        }
        if (comment != null) {
            return comment;
        }
        if (project.isOpenedOtherVersion()) {
            var fileData = project.getFileData();
            var authorName = Optional.ofNullable(fileData.getAuthor()).map(UserInfo::getName).orElse(null);
            return Comments.restoredFrom(authorName, fileData.getModifiedAt());
        }
        return Comments.saveProject(project.getBusinessName());
    }

    private void requireGranted(AProjectArtefact project, Permission permission) {
        if (!designRepositoryAclService.isGranted(project, List.of(permission))) {
            throw new ForbiddenException("default.message");
        }
    }

    /**
     * Refuses to save a project whose files no longer make it a project when the user may not delete it.
     *
     * <p>Such a save deletes the project from the design repository, so it takes the permission to delete the project.
     * Nobody has it while creating and deleting projects is not permitted. A project edited in place writes nothing
     * when it is saved: its files are in the design repository already.
     */
    private void requireStaysProject(RulesProject project) {
        var detectByExcelFiles = Boolean.TRUE.equals(
                environment.getProperty(AdministrationSettings.PROJECT_DETECT_BY_EXCEL_FILES, Boolean.class));
        if (!project.isInPlace()
                && !ProjectDiscovery.isFound(project.filesUnder(), project.getDesignRepository(), detectByExcelFiles)
                && !aclProjectsHelper.hasPermission(project, BasePermission.DELETE)) {
            throw new ConflictException("project.save.deletes.message");
        }
    }

    private void validateComment(RulesProject project, @Nullable String comment) {
        if (project.isLocalOnly() || !project.getDesignRepository().supports().comments()) {
            return;
        }
        try {
            CommentValidator.forRepo(project.getRepository().getId()).validate(comment);
        } catch (Exception e) {
            throw new BadRequestException("repo.invalid.comment.message", new Object[]{e.getMessage()});
        }
    }

    private void commit(RulesProject project) throws ProjectException {
        try {
            getWebStudio().saveProject(project);
        } catch (ProjectException e) {
            if (e.getCause() instanceof MergeConflictException mergeConflictEx) {
                var conflictInfo = MergeConflictInfo.builder()
                        .details(mergeConflictEx.getDetails())
                        .project(project)
                        .build();
                eventPublisher.publishEvent(new SaveMergeConflictEvent(project, conflictInfo));
                throw new ConflictException("project.save.merge.conflict.message");
            }
            if (e instanceof ChangedOutsideException changed) {
                // Saving would overwrite what another program wrote into the design repository since the open.
                var files = changed.getPaths().stream().map(path -> path.substring(1)).toList();
                throw new ConflictException("project.save.changed.outside.message", String.join(", ", files));
            }
            if (e instanceof RepositoryWriteException failed) {
                log.error("Failed to save the '{}' project.", project.getBusinessName(), failed);
                throw repositoryFailed("project.save.repository.failed.message", failed);
            }
            throw e;
        }
    }

    /** Why the project cannot be deleted in the state it is in. */
    private static ConflictException deleteRefusal(RulesProject project) {
        if (!project.isLocalOnly()
                && project.getDesignRepository().supports().branches()
                && project.getVersion() == null) {
            return new ConflictException("project.delete.branch.message");
        }
        return new ConflictException(project.isLocked() ? "project.delete.locked.message" : "project.delete.message");
    }

    /**
     * The answer to a save or a deletion the design repository could not store: a database or a remote that cannot be
     * reached, a folder that cannot be written, a Git server that refuses the push. It names the repository and what
     * it answered, rather than that the action failed.
     */
    private static ConflictException repositoryFailed(String message, RepositoryWriteException e) {
        var cause = ExceptionUtils.getRootCause(e);
        return new ConflictException(message,
                e.getRepositoryName(),
                Objects.requireNonNullElse(cause.getMessage(), cause.getClass().getSimpleName()));
    }

    private void close(RulesProject project, boolean discardChanges) throws ProjectException {
        requireGranted(project, BasePermission.READ);
        if (project.isDeleted()) {
            throw new ConflictException("project.close.deleted.message", project.getBusinessName());
        } else if (project.isInPlace()) {
            throw new ConflictException("project.close.in-place.message", project.getBusinessName());
        } else if (!projectStateValidator.canClose(project)) {
            throw new ConflictException("project.close.conflict.message");
        }
        // We must release module info because it can hold jars.
        // We cannot rely on studio.getProject() to determine if closing project is compiled inside
        // studio.getModel()
        // because project could be changed or cleared before (See studio.reset() usages). Also that project can be
        // a dependency of other. That's why we must always clear moduleInfo when closing a project.
        releaseToDiscard(project, discardChanges);
        deleteProjectHistory(project.getBusinessName());
        var branch = project.getBranch();
        var supportsBranches = project.isSupportsBranches();
        project.close();
        if (supportsBranches && branch != null && !Objects.equals(branch, project.getBranch())) {
            getUserWorkspace().setProjectBranch(project, branch);
        }
        publishStateChanged(project);
    }

    public void delete(RulesProject project, @Nullable String comment) {
        if (!aclProjectsHelper.hasPermission(project, BasePermission.DELETE)) {
            throw new ForbiddenException("default.message");
        }
        if (!projectStateValidator.canDelete(project)) {
            throw deleteRefusal(project);
        }

        var normalizedComment = project.isLocalOnly() || !project.getDesignRepository().supports().comments()
                ? null
                : StringUtils.trimToNull(comment);
        validateComment(project, normalizedComment);
        var localOnly = project.isLocalOnly();
        var repository = project.getDesignRepository();
        var branch = project.getBranch();
        var aclPath = localOnly ? null : designRepositoryAclService.getPath(project);
        // The repository forgets the folder of a deleted project, so the audit log is told it beforehand.
        var path = localOnly ? null : Place.pathOf(project);

        var projectId = project.getProjectId();
        releaseCompiled(project);
        closeProjectForAllUsers(project);
        try {
            deleteAuthorizedProject(project, normalizedComment);
        } catch (RepositoryWriteException e) {
            log.error("Failed to delete the '{}' project.", project.getBusinessName(), e);
            throw repositoryFailed("project.delete.repository.failed.message", e);
        } catch (ProjectException e) {
            log.warn("Failed to delete project '{}'", project.getBusinessName(), e);
            throw new ConflictException("project.delete.message");
        }
        var indexPublished = localOnly || refreshProjectIndex(repository, branch);
        var removedPermissions = !localOnly && indexPublished && isAclLeftBehind(repository, aclPath)
                ? removeAcl(repository.getId(), aclPath)
                : Map.<Sid, List<Permission>>of();
        if (!localOnly) {
            auditor.deleted(project, path, normalizedComment, removedPermissions);
        }
        workspaceManager.refreshWorkspaces();
        getWebStudio().reset(projectId);
        publishStateChanged(project);
        if (!indexPublished) {
            throw new ConflictException("project.delete.indexing.incomplete.message");
        }
    }

    /**
     * Deletes a project after {@link #delete(RulesProject, String)} has verified its project-level permission.
     *
     * <p>Readable cross-branch snapshots use ACL-decorated repositories. Their generic delete check targets the
     * parent repository path, which is correct for an arbitrary child but would replace the project-level permission
     * already verified by this service. The original repository keeps the same branch and performs the authorized
     * project write.
     */
    private void deleteAuthorizedProject(RulesProject project, @Nullable String comment) throws ProjectException {
        var repository = project.getRepository();
        var originalRepository = unwrapRepository(repository);
        if (originalRepository == repository) {
            project.delete(comment);
            return;
        }

        var designProject = new AProject(originalRepository, project.getFileData());
        designProject.delete(getUserWorkspace().getUser(), comment);
    }

    private boolean refreshProjectIndex(Repository repository, @Nullable String branch) {
        return ProjectIndex.awaitBranch(getUserWorkspace().getDesignTimeRepository(), repository, branch);
    }

    private boolean refreshRepositoryIndex(Repository repository) {
        return ProjectIndex.awaitRepository(getUserWorkspace().getDesignTimeRepository(), repository);
    }

    /**
     * Whether the access list of a deleted project's folder is left behind: no project of any branch lives in the
     * folder, even one the caller cannot read.
     *
     * <p>A repository without branches holds a deleted project nowhere else. In a repository with branches the
     * list stays while the repository is not indexed whole: a branch not read yet may hold the folder.
     */
    private boolean isAclLeftBehind(Repository repository, String aclPath) {
        return !repository.supports().branches()
                || projectFoldersOf(repository).useOf(aclPath) == ProjectFolders.Use.FREE;
    }

    private ProjectFolders projectFoldersOf(Repository repository) {
        return ProjectFolders.of(getUserWorkspace().getDesignTimeRepository(), repository.getId());
    }

    /**
     * Removes the access list of a folder.
     *
     * @return the permissions removed, by subject
     */
    private Map<Sid, List<Permission>> removeAcl(String repositoryId, String aclPath) {
        var removed = designRepositoryAclService.listPermissions(repositoryId, aclPath);
        designRepositoryAclService.deleteAcl(repositoryId, aclPath);
        return removed;
    }

    /**
     * Closes a project in every user workspace before it is removed from the design repository.
     *
     * <p>A workspace holds the project in a folder named after it. That name is usually the same everywhere, but a
     * rename in {@code rules.xml} that is not saved yet moves only the folder of the user who made it. Both names
     * are therefore closed, so no user is left with a copy of a project that no longer exists.
     */
    private void closeProjectForAllUsers(RulesProject project) {
        var businessName = project.getBusinessName();
        var mainBusinessName = project.getMainBusinessName();
        var branch = project.getBranch();
        var repoId = project.getRepository().getId();

        try {
            ProjectHistoryService.deleteHistory(getUserWorkspace(), project);
            if (project.isOpened()) {
                project.close();
            }
        } catch (Exception e) {
            log.warn("Failed to close project '{}' before deletion", businessName, e);
        }

        var workspacesRoot = getUserWorkspace().getLocalWorkspace().getLocation().getParentFile();
        var files = workspacesRoot.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            closeProjectInWorkspace(file, repoId, businessName, branch);
            if (!Objects.equals(mainBusinessName, businessName)) {
                closeProjectInWorkspace(file, repoId, mainBusinessName, branch);
            }
        }
    }

    private void closeProjectInWorkspace(File file, String repoId, String businessName, @Nullable String branch) {
        if (!file.isDirectory() || LockEngineImpl.LOCKS_FOLDER_NAME.equals(file.getName())) {
            return;
        }
        try {
            // Not through a workspace: one opened here for a user who is not signed in would be kept for good
            var repository = localWorkspaceManager.getRepository(file.getName(), repoId);
            repository.initialize();

            var projectState = repository.getProjectState(businessName);
            var savedRepoId = projectState.getRepositoryId();
            var savedData = projectState.getFileData();
            var savedBranch = savedData == null ? null : savedData.getBranch();

            if (Objects.equals(savedRepoId, repoId) && Objects.equals(savedBranch, branch)) {
                var fileData = new FileData();
                fileData.setName(businessName);
                repository.delete(fileData);
            }
        } catch (Exception e) {
            log.warn("Failed to close project '{}' in workspace '{}'", businessName, file.getName(), e);
        }
    }

    /**
     * Open project
     *
     * @param openDependencies open project dependencies
     * @throws ProjectException if failed to open project
     */
    public void open(RulesProject project, boolean openDependencies) throws ProjectException {
        open(project, openDependencies, ProjectStatusUpdateModel.builder().build());
    }

    private void open(RulesProject project,
                      boolean openDependencies,
                      ProjectStatusUpdateModel model) throws ProjectException {
        requireGranted(project, BasePermission.READ);
        var workspace = getUserWorkspace();
        var wasOpened = project.isOpened();
        var changeView = StringUtils.isNotBlank(model.branch()) || StringUtils.isNotBlank(model.revision());
        if (project.isDeleted()) {
            throw new ConflictException("project.open.deleted.message", project.getBusinessName());
        } else if (project.isLocalOnly() || (!wasOpened || !changeView) && !projectStateValidator.canOpen(project)) {
            throw new ConflictException("project.open.conflict.message");
        }

        if (StringUtils.isNotBlank(model.revision())) {
            var historic = new AProject(project.getDesignRepository(),
                    project.getDesignFolderName(),
                    model.revision());
            if (historic.getFileData() == null) {
                throw new NotFoundException("project.revision.message", model.revision());
            }
            if (workspace.isOpenedOtherProject(historic)) {
                throw new ConflictException("open.duplicated.project");
            }
        }
        // Do we really need to check this if we have a version?
        if (workspace.isOpenedOtherProject(project)) {
            throw new ConflictException("open.duplicated.project");
        }

        if (wasOpened && changeView) {
            // We must clear module info and release project lock
            // because project was already opened and we are going to open it in another branch or revision
            releaseToDiscard(project, Boolean.TRUE.equals(model.discardChanges()));
            project.releaseMyLock();
        }

        if (StringUtils.isNotBlank(model.branch())) {
            switchToBranch(project, model.branch(), Boolean.TRUE.equals(model.discardChanges()));
        }

        openRequestedView(project, model, wasOpened);

        var reopened = moveDependenciesToBranchOf(project, model);
        if (openDependencies) {
            openAllDependencies(project, reopened);
        }
        publishStateChanged(project);
    }

    /**
     * Opens the revision the model asks for, or else the project itself: in the requested branch, or as a project
     * that is not opened yet.
     */
    private static void openRequestedView(RulesProject project,
                                          ProjectStatusUpdateModel model,
                                          boolean wasOpened) throws ProjectException {
        if (StringUtils.isNotBlank(model.revision())) {
            project.openVersion(model.revision());
        } else {
            if (StringUtils.isNotBlank(model.branch()) || !wasOpened) {
                project.open();
            } else {
                throw new ConflictException("project.open.conflict.message");
            }
        }
    }

    private void switchToBranch(RulesProject project, String branchName, boolean discardChanges) throws ProjectException {
        if (!project.isSupportsBranches()) {
            throw new ConflictException("project.branch.unsupported.message");
        }
        var previousBranch = project.getBranch();
        if (Objects.equals(previousBranch, branchName)) {
            if (log.isDebugEnabled()) {
                log.debug("Project '{}' is already opened in branch '{}'", project.getBusinessName(), branchName);
            }
            return;
        }

        var wasOpened = project.isOpened();
        if (wasOpened) {
            // We must clear module info and release project lock
            // because project was already opened and we are going to open it in another branch or revision
            releaseToDiscard(project, discardChanges);
            project.releaseMyLock();
        }

        var previousBusinessName = project.getBusinessName();
        var workspace = getUserWorkspace();
        workspace.setProjectBranch(project, branchName);
        if (project.getLastHistoryVersion() == null) {
            workspace.setProjectBranch(project, previousBranch);
            throw new ConflictException("project.switch.branch.failed.message", branchName);
        }
        if (wasOpened) {
            if (project.isDeleted()) {
                project.close();
            } else {
                // Update files
                deleteProjectHistory(previousBusinessName);
                if (workspace.isOpenedOtherProject(project)) {
                    throw new ConflictException("open.duplicated.project");
                }
                project.open();
            }
        }
        publishStateChanged(project);
    }

    /**
     * Lets go of what the session has compiled, once the requests at work with another project have ended.
     *
     * <p>The turn ends here. The work in the repository that follows takes long, and another project is read meanwhile.
     */
    private void releaseCompiled(RulesProject project) {
        var webStudio = getWebStudio();
        webStudio.inTurn(project.getProjectId(), () -> webStudio.getModel().clearModuleInfo());
    }

    /**
     * Lets go of what the session has compiled, as {@link #releaseCompiled} does, before the changes of the project
     * are discarded.
     *
     * <p>A project with changes that the caller did not agree to lose is refused before the wait for the turn. It is
     * asked again after the wait, as another request may have changed the project meanwhile.
     */
    private void releaseToDiscard(RulesProject project, boolean discardChanges) {
        requireDiscardForModifiedProject(project, discardChanges);
        var webStudio = getWebStudio();
        webStudio.inTurn(project.getProjectId(), () -> {
            requireDiscardForModifiedProject(project, discardChanges);
            webStudio.getModel().clearModuleInfo();
            webStudio.getModel().forgetMessages();
        });
    }

    private void deleteProjectHistory(String businessName) throws ProjectException {
        try {
            ProjectHistoryService.deleteHistory(getUserWorkspace(), businessName);
        } catch (IOException e) {
            if (log.isDebugEnabled()) {
                log.debug(e.getMessage(), e);
            }
            throw new ProjectException("Failed to delete project history", e);
        }
    }

    private static void requireDiscardForModifiedProject(RulesProject project, boolean discardChanges) {
        if (project.isModified() && !discardChanges) {
            throw new ConflictException("project.close.modified.message");
        }
    }

    /**
     * Moves the dependencies of a project to the branch the project is on, when the model asks for it.
     *
     * <p>A dependency moves when the project, or a dependency already on that branch, declares it there, so what
     * moves is read from the branch it moves to. Only the dependencies of the project's own repository move: a
     * dependency of another repository keeps its branch, because nothing keeps the branches of two repositories
     * in step, and so does a dependency reached only through one.
     *
     * <p>A dependency with unsaved changes keeps its branch and its changes, and so do one the branch of the project
     * does not hold and one the client is merging. What only such a dependency declares stays where it is too.
     *
     * @return the dependencies that were open and are now open on the branch of the project
     */
    private Set<RulesProject> moveDependenciesToBranchOf(RulesProject project,
                                                         ProjectStatusUpdateModel model) throws ProjectException {
        var branch = project.getBranch();
        if (!Boolean.TRUE.equals(model.switchDependencies()) || !project.isSupportsBranches() || branch == null) {
            return Set.of();
        }
        var repositoryId = project.getRepository().getId();
        var reopened = new HashSet<RulesProject>();
        var seen = new HashSet<RulesProject>();
        var onBranch = new ArrayDeque<RulesProject>();
        onBranch.add(project);
        while (!onBranch.isEmpty()) {
            for (var dependency : declaredInRepository(onBranch.remove(), repositoryId)) {
                if (seen.add(dependency) && followsBranch(dependency, branch, reopened)) {
                    onBranch.add(dependency);
                }
            }
        }
        return reopened;
    }

    /**
     * The projects of the given repository that the project declares itself in its {@code rules.xml}.
     */
    private List<RulesProject> declaredInRepository(RulesProject project, String repositoryId) {
        return projectDependencyResolver.getDependencies(project)
                .stream()
                .filter(dependency -> !dependency.transitive())
                .map(ProjectDependency::project)
                .filter(Objects::nonNull)
                .filter(RulesProject::isSupportsBranches)
                .filter(dependency -> dependency.getRepository().getId().equals(repositoryId))
                .toList();
    }

    /**
     * Puts a dependency on the branch, unless it is there already.
     *
     * <p>A switch that fails puts the dependency back on its branch. When it cannot go back, an open dependency is
     * opened again on the branch it is on now, or closed when that fails too, so a copy always matches its branch.
     *
     * @param reopened collects the dependency when it was open and is reopened on the branch
     * @return whether the dependency is on the branch now
     */
    private boolean followsBranch(RulesProject dependency,
                                  String branch,
                                  Set<RulesProject> reopened) throws ProjectException {
        var previousBranch = dependency.getBranch();
        if (branch.equals(previousBranch)) {
            return true;
        }
        if (getMergeLauncher().isRunning(() -> dependency)) {
            // The project is read-only for the client while its merge runs.
            log.info("Dependency '{}' stays on branch '{}': it is being merged.", dependency.getBusinessName(),
                    previousBranch);
            return false;
        }
        var wasOpened = dependency.isOpened();
        try {
            // A modified dependency is refused here, before anything of it changes.
            switchToBranch(dependency, branch, false);
        } catch (ConflictException | ProjectException e) {
            var reason = e instanceof ConflictException conflict ? conflict.getErrorCode() : e.getMessage();
            if (restoreBranch(dependency, previousBranch)) {
                log.info("Dependency '{}' stays on branch '{}': {}", dependency.getBusinessName(), previousBranch,
                        reason);
                return false;
            }
            log.warn("Dependency '{}' cannot go back to branch '{}' after: {}", dependency.getBusinessName(),
                    previousBranch, reason);
            if (wasOpened) {
                openOrClose(dependency);
            }
        }
        if (wasOpened) {
            reopened.add(dependency);
        }
        return true;
    }

    /**
     * Brings the copy of a dependency up to the branch it is on now.
     *
     * <p>When that fails, the dependency is closed rather than show the copy of one branch as another, and the
     * failure is passed on. The dependency has no unsaved changes here, so closing it loses nothing.
     */
    private static void openOrClose(RulesProject dependency) throws ProjectException {
        try {
            dependency.open();
        } catch (ProjectException openFailure) {
            try {
                dependency.close();
            } catch (ProjectException closeFailure) {
                openFailure.addSuppressed(closeFailure);
            }
            throw openFailure;
        }
    }

    /**
     * Puts a dependency back on its branch when a switch failed after the branch had changed, so the dependency
     * matches the copy it keeps.
     *
     * @return whether the dependency is on its previous branch, which it is when the switch never changed it
     */
    private boolean restoreBranch(RulesProject dependency, @Nullable String previousBranch) {
        if (previousBranch == null || previousBranch.equals(dependency.getBranch())) {
            return true;
        }
        try {
            getUserWorkspace().setProjectBranch(dependency, previousBranch);
            return true;
        } catch (ProjectException e) {
            log.debug("Dependency '{}' cannot be put back on branch '{}'.", dependency.getBusinessName(),
                    previousBranch, e);
            return false;
        }
    }

    /**
     * Opens every dependency of the project.
     *
     * <p>A dependency with unsaved changes is open already and stays as it is: opening it again would overwrite
     * its changes. A dependency the move has just reopened is not opened a second time, and one the client is
     * merging stays read-only while its merge runs.
     */
    private void openAllDependencies(RulesProject project, Set<RulesProject> reopened) throws ProjectException {
        for (RulesProject dependency : projectDependencyResolver.getProjectDependencies(project)) {
            if (!dependency.isModified() && !reopened.contains(dependency)
                    && !getMergeLauncher().isRunning(() -> dependency)) {
                dependency.open();
            }
        }
    }

    /**
     * Create a new branch, recorded in the audit log.
     *
     * <p>It takes the Write permission on the project. No role on the repository is needed.
     *
     * @param model   branch creation model
     * @throws ProjectException if failed to create a new branch
     */
    public void createBranch(RulesProject project, CreateBranchModel model) throws ProjectException {
        if (!project.isSupportsBranches()) {
            throw new ConflictException("project.branch.unsupported.message");
        }
        requireManageBranches(project);
        // The permission on the project is enough. The secured repository asks for it on the whole repository.
        var repository = unwrapBranchRepository(project.getDesignRepository());
        var validator = newBranchValidatorFactory.apply(repository);
        validationProvider.validate(model.getBranch(), validator);
        String firstCommit;
        try {
            var startPoint = StringUtils.isNotBlank(model.getRevision()) ? model.getRevision() : project.getBranch();
            firstCommit = repository.createRepositoryBranch(model.getBranch(), startPoint);
            if (firstCommit == null) {
                // Another user created a branch with this name after the validation.
                throw new ConflictException("project.branch.create.failed.message");
            }
            auditor.branchCreated(repository.getId(), model.getBranch(), startPoint, project.getBusinessName());
        } catch (AccessDeniedException e) {
            throw new ForbiddenException("default.message");
        } catch (IOException e) {
            throw new ProjectException("Failed to create branch", e);
        }
        if (!refreshProjectIndex(repository, model.getBranch())) {
            throw new ConflictException("project.indexing.incomplete.message");
        }
        requireProjectInNewBranch(project, repository, model.getBranch(), firstCommit);
        publishStateChanged(project);
    }

    /**
     * Deletes a branch just created when the project is not found in it, and refuses the creation. Such a branch,
     * cut from a commit where the folder is not a project, could not be opened, so nothing is left behind.
     *
     * <p>The method does not delete the branch if another user saved changes to it.
     */
    private void requireProjectInNewBranch(RulesProject project,
                                           BranchRepository repository,
                                           String branch,
                                           String firstCommit) {
        var found = getUserWorkspace().getDesignTimeRepository()
                .getBranchedProject(repository.getId(), project.getDesignProjectName())
                .flatMap(branchedProject -> branchedProject.entry(branch))
                .isPresent();
        if (found) {
            return;
        }
        try {
            repository.deleteRepositoryBranch(branch, firstCommit);
            auditor.branchDeleted(repository.getId(), branch, project.getBusinessName());
        } catch (IOException e) {
            log.warn("Failed to delete the branch '{}' the project '{}' is not found in.", branch,
                    project.getBusinessName(), e);
        }
        refreshRepositoryIndex(repository);
        throw new ConflictException("project.branch.not.project.message", project.getBusinessName());
    }

    /**
     * The design repository of a project, read from the project itself.
     *
     * <p>A project that exists only in the local workspace has no design repository, and nothing is
     * reported for it.
     */
    private @Nullable ProjectRepositoryModel mapRepositoryInfo(RulesProject project) {
        if (project.isReadOnly()) {
            // Downloaded from the Maven repository: the repository of its own it is opened in
            var repository = project.getRepository();
            return new ProjectRepositoryModel(repository.getName(),
                    DownloadedProjectRepository.TYPE,
                    new RepositoryFeatures(repository.supports()));
        }
        if (project.isLocalOnly()) {
            return null;
        }
        var repository = project.getDesignRepository();
        return new ProjectRepositoryModel(repository.getName(),
                RepositoryConfiguration.getType(repository.getId(), environment),
                new RepositoryFeatures(repository.supports()));
    }

    /**
     * Lists the branches of a project, in the given {@link BranchScope}, each marked as protected and as the
     * repository base branch.
     */
    public List<ProjectBranchInfo> getBranches(RulesProject project, BranchScope scope) {
        if (!project.isSupportsBranches()) {
            throw new ConflictException("project.branch.unsupported.message");
        }
        requireGranted(project, BasePermission.READ);
        var repository = unwrapBranchRepository(project.getDesignRepository());
        var baseBranch = repository.getBaseBranch();
        return branchNames(repository, project, scope).stream()
                .map(branch -> ProjectBranchInfo.builder()
                        .name(branch)
                        .protectedFlag(repository.isBranchProtected(branch))
                        .base(branch.equals(baseBranch))
                        .build())
                .toList();
    }

    /**
     * Refuses the branch deletion unless the caller may delete every project that no other branch holds.
     *
     * <p>Deleting a branch removes those projects for good, which is what deleting a project is for and what the
     * delete permission guards. The branch is deleted repository-wide, so the check covers every project it holds
     * alone, not only the one the request addressed.
     *
     * <p>The holders come from the project index. An index that has no entry for the addressed project — a
     * repository still being indexed, or a branch it failed to read — answers "not known", not "no holders", so
     * the addressed project counts as held alone and the deletion still asks for the delete permission.
     *
     * @return the projects the deletion removes, by the folder their access list is kept at
     */
    private Map<String, Place> requireDeletionOfProjectsHeldOnlyBy(RulesProject project,
                                                                   String repositoryId,
                                                                   String branch) {
        var designTimeRepository = getUserWorkspace().getDesignTimeRepository();
        var removed = new LinkedHashMap<String, Place>();
        if (designTimeRepository.isLastProjectBranch(repositoryId, project.getDesignProjectName(), branch)) {
            requireDeletePermission(project);
            removed.put(designRepositoryAclService.getPath(project), Place.project(project));
        }
        for (AProject held : designTimeRepository.getProjectsHeldOnlyBy(repositoryId, branch)) {
            requireDeletePermission(held);
            removed.computeIfAbsent(designRepositoryAclService.getPath(held), path -> Place.project(held));
        }
        return removed;
    }

    /**
     * Removes the access lists of the projects a deleted branch held alone, as deleting each project would.
     *
     * <p>The branch is gone by then, so a failure leaves the access lists in place and fails nothing: the creation
     * of the next project in such a folder replaces what is left there.
     *
     * @param removed the projects the deletion removed, by the folder their access list is kept at
     */
    private void removeAclsLeftBy(Repository repository, Map<String, Place> removed) {
        if (removed.isEmpty()) {
            return;
        }
        try {
            var folders = projectFoldersOf(repository);
            removed.forEach((aclPath, place) -> {
                if (folders.useOf(aclPath) == ProjectFolders.Use.FREE) {
                    auditor.rolesRevoked(place, removeAcl(repository.getId(), aclPath));
                }
            });
        } catch (RuntimeException e) {
            log.warn("Failed to remove the access lists of the projects deleted with a branch of repository '{}'.",
                    repository.getId(), e);
        }
    }

    /**
     * Refuses a user who cannot write to all the files with unmerged changes. Unmerged changes are the changes that the
     * main branch does not have. The deletion of the branch loses them.
     *
     * <p>If the user can write to the whole repository, the method does not compare the branch.
     *
     * @param project the project that the user can write to. The method does not check its files one by one
     * @return the last commit of the compared branch, or {@code null} if the method did not compare the branch
     */
    private @Nullable String requireWriteToUnmergedChanges(RulesProject project,
                                                           BranchRepository repository,
                                                           String branch) throws IOException {
        if (mayWrite(repository, null)) {
            return null;
        }
        var unmerged = repository.getUnmergedChanges(branch);
        var projectFolder = designRepositoryAclService.getPath(project) + "/";
        var mayLose = unmerged.files()
                .stream()
                .allMatch(file -> ("/" + file).startsWith(projectFolder) || mayWrite(repository, file));
        if (!mayLose) {
            throw new ForbiddenException("project.branch.delete.unmerged.message");
        }
        return unmerged.tip();
    }

    /** Deletes a branch. If there is a checked commit, deletes the branch only if this commit is its last one. */
    private static void deleteBranch(BranchRepository repository,
                                     String branch,
                                     @Nullable String checkedTip) throws IOException {
        if (checkedTip == null) {
            repository.deleteRepositoryBranch(branch);
        } else {
            repository.deleteRepositoryBranch(branch, checkedTip);
        }
    }

    /** Whether the user may write to a path of the repository, or to the whole repository when there is no path. */
    private boolean mayWrite(BranchRepository repository, @Nullable String path) {
        return designRepositoryAclService.isGranted(repository.getId(), path, List.of(BasePermission.WRITE));
    }

    private void requireDeletePermission(AProject project) {
        if (!aclProjectsHelper.hasPermission(project, BasePermission.DELETE)) {
            throw new ForbiddenException("project.branch.delete.last.message");
        }
    }

    private List<String> branchNames(BranchRepository repository, RulesProject project, BranchScope scope) {
        var projectBranches = projectBranches(project);
        return switch (scope) {
            case PROJECT -> projectBranches;
            case REPOSITORY -> repositoryBranches(repository, projectBranches);
        };
    }

    /**
     * Every branch of the repository, ordered case-insensitively.
     *
     * <p>A repository that cannot be read answers with the branches holding the project, so a project never
     * loses the branch it is on.
     */
    private List<String> repositoryBranches(BranchRepository repository, List<String> projectBranches) {
        try {
            return List.copyOf(Stream.concat(repository.listBranches().stream(), projectBranches.stream())
                    .collect(StreamUtils.toTreeSet(String.CASE_INSENSITIVE_ORDER)));
        } catch (IOException e) {
            log.warn("Cannot list the branches of repository '{}'.", repository.getId(), e);
            return projectBranches;
        }
    }

    private List<String> projectBranches(RulesProject project) {
        var entries = getUserWorkspace().getDesignTimeRepository()
                .getBranchedProject(project.getDesignRepository().getId(), project.getDesignProjectName())
                .map(branchedProject -> branchedProject.entries().keySet())
                .orElse(Set.of());
        if (!entries.isEmpty()) {
            return entries.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        }
        return StringUtils.isBlank(project.getBranch()) ? List.of() : List.of(project.getBranch());
    }

    /**
     * Delete a branch from the repository that hosts the project.
     *
     * <p>The user must have the Write permission on the project. The deletion loses the changes that the main branch
     * does not have. The user must also have the Write permission on every file with such changes. The Write permission
     * on the repository covers all the files. The method does not delete a branch that gets a new commit after this
     * check.
     *
     * <p>The repository main branch cannot be deleted, and a missing branch is reported as not found. When the project
     * is currently opened on the branch being deleted, it is released first. Deleting a protected branch requires an
     * eligible user and the {@code force} flag. The deletion is recorded in the audit log.
     *
     * <p>A branch on which the project is locked by another user cannot be deleted: the lock means the user
     * is editing the project there. The lock owner can delete the branch.
     *
     * @param project    project that identifies the target repository
     * @param branchName branch to delete
     * @param force      confirmation flag to bypass protected-branch restrictions
     */
    public void deleteBranch(RulesProject project, String branchName, boolean force) {
        if (!project.isSupportsBranches()) {
            throw new ConflictException("project.branch.unsupported.message");
        }
        requireManageBranches(project);
        // The method checks the lost changes. The secured repository asks for the role on the whole repository.
        var repository = unwrapBranchRepository(project.getDesignRepository());
        var repositoryId = repository.getId();
        var projectName = project.getBusinessName();
        try {
            var branch = repository.listBranches()
                    .stream()
                    .filter(candidate -> candidate.equalsIgnoreCase(branchName))
                    .findFirst()
                    .orElseThrow(() -> new NotFoundException("repository.branch.message"));
            if (repository.getBaseBranch().equalsIgnoreCase(branch)) {
                throw new ConflictException("project.branch.delete.base.message");
            }
            var checkedTip = requireWriteToUnmergedChanges(project, repository, branch);
            // The next check reads the index, so refresh the index first.
            if (!refreshRepositoryIndex(repository)) {
                throw new ConflictException("project.branch.delete.indexing.message");
            }
            var removed = requireDeletionOfProjectsHeldOnlyBy(project, repositoryId, branch);
            requireNotLockedByAnotherUser(project, repository, branch);
            bypassService.requireBypassOrThrow(repository, branch, project, force);
            var onDeletedBranch = branch.equals(project.getBranch());
            var restoreOpenedState = onDeletedBranch && releaseProject(project);
            try {
                deleteBranch(repository, branch, checkedTip);
            } catch (IOException e) {
                if (restoreOpenedState) {
                    reopenAfter(e, project);
                }
                throw e;
            }
            if (onDeletedBranch) {
                deleteHistory(projectName);
            }
            auditor.branchDeleted(repositoryId, branch, projectName);
            auditor.bypassed(repository, branch, projectName);
            if (!refreshRepositoryIndex(repository)) {
                throw new ProjectException("The deleted branch was not published by the project index.");
            }
            removeAclsLeftBy(repository, removed);
            var workspace = getUserWorkspace();
            workspace.refresh();
            if (restoreOpenedState) {
                findWorkspaceProject(workspace, repositoryId, projectName).ifPresent(remainingProject -> {
                    try {
                        open(remainingProject, false);
                    } catch (ProjectException e) {
                        throw new ConflictException("project.branch.delete.failed.message").causedBy(e);
                    }
                });
            }
        } catch (AccessDeniedException e) {
            throw new ForbiddenException("default.message");
        } catch (IOException | ProjectException e) {
            log.warn("Failed to delete branch '{}' from project '{}'", branchName, project.getBusinessName(), e);
            throw new ConflictException("project.branch.delete.failed.message");
        }
        publishStateChanged(project);
    }

    private static BranchRepository unwrapBranchRepository(Repository repository) {
        return (BranchRepository) unwrapRepository(repository);
    }

    private static Repository unwrapRepository(Repository repository) {
        while (repository instanceof RepositoryDelegate delegate) {
            repository = delegate.getOriginal();
        }
        return repository;
    }

    private static Optional<RulesProject> findWorkspaceProject(UserWorkspace workspace,
                                                               String repositoryId,
                                                               String projectName) {
        return workspace.getProjectsByName(projectName, false)
                .stream()
                .filter(project -> repositoryId.equals(project.getDesignRepository().getId()))
                .findFirst();
    }

    /**
     * Rejects the branch deletion when the project on that branch is locked by another user.
     *
     * <p>The lock key includes the branch, so the check targets the branch being deleted, not the branch
     * the caller is currently on. The caller's own lock does not block the deletion.
     *
     * <p>The lock is looked up by the caller-visible project path. A project moved or renamed inside the
     * target branch of a mapped repository is not matched: the lock model identifies a project by its
     * path, and every lock check shares this limitation.
     *
     * @param project    project that identifies the lock
     * @param repository repository that hosts the branch
     * @param branchName branch to delete
     */
    private void requireNotLockedByAnotherUser(RulesProject project, BranchRepository repository, String branchName) {
        var lockInfo = getUserWorkspace().getProjectsLockEngine()
                .getLockInfo(repository.getId(), branchName, project.getRealPath());
        if (lockInfo.isLocked() && !lockInfo.getLockedBy().equals(getUserWorkspace().getUser().getUserName())) {
            throw new ConflictException("project.branch.delete.locked.message", lockInfo.getLockedBy());
        }
    }

    /**
     * Releases a project before the deletion of its branch. Clears the module info and closes the project, so that no
     * resources use the branch.
     *
     * @return {@code true} if the project was open
     * @throws ProjectException if the project cannot be closed
     */
    private boolean releaseProject(RulesProject project) throws ProjectException {
        releaseCompiled(project);
        var wasOpened = project.isOpened();
        if (wasOpened) {
            project.close();
        }
        return wasOpened;
    }

    /** Opens the project again after a failed deletion of its branch. If this fails, the project stays closed. */
    private void reopenAfter(IOException failure, RulesProject project) {
        try {
            open(project, false);
        } catch (ProjectException | RuntimeException e) {
            failure.addSuppressed(e);
        }
    }

    /** Deletes the edit history of a project after the deletion of its branch. Only logs a failure. */
    private void deleteHistory(String projectName) {
        try {
            ProjectHistoryService.deleteHistory(getUserWorkspace(), projectName);
        } catch (IOException e) {
            log.warn("Failed to delete the edit history of the project '{}'.", projectName, e);
        }
    }

    /** Refuses a user who cannot write to the project. */
    private void requireManageBranches(RulesProject project) {
        if (!aclProjectsHelper.hasPermission(project, BasePermission.WRITE)) {
            throw new ForbiddenException("default.message");
        }
    }

    /**
     * Get project tables.
     *
     * <p>A query naming a module answers with that module's tables alone. Such a read is served as soon as the named
     * module is compiled, without waiting for the rest of the project: opening a module compiles it before anything
     * else, and the modules that follow are of no interest to the answer. A query naming no module answers for the
     * whole project and waits for all of it, as it always has.
     *
     * @param query   filter query
     * @param page    pagination parameters
     * @return project tables
     */
    public PageResponse<SummaryTableView> getTables(RulesProject asRequested,
                                                    ProjectTableCriteriaQuery query,
                                                    Pageable page) {
        var project = openedProjectService.inTurn(asRequested);
        // A project declaring no module has no table to list and nothing to open. It is a project the table creator
        // is expected to work on — it is where the first module comes from — so it answers empty rather than 404.
        var projectDescriptor = getProjectDescriptor(project);
        var modules = projectDescriptor.getModules();
        if (modules.isEmpty()) {
            return PageResponse.of(List.of(), page, 0L);
        }
        var requestedModule = query.getModule().orElse(null);
        var scope = searchScopeOf(query, requestedModule);
        var module = requestedModule == null ? modules.getFirst() : modules.stream()
                .filter(declared -> requestedModule.equals(declared.getName()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException(NO_SUCH_MODULE));

        var handle = openProject(projectDescriptor, project, module);
        // Opening the module has already compiled it, so a module-scoped answer is ready. A wider answer has to
        // wait for the modules that are still being compiled behind it.
        var moduleModel = scope == SearchScope.CURRENT_MODULE ? handle.project() : handle.awaitCompiled();

        // Which of the versions of a table answers a call is decided by its dimension properties, and only the
        // dictionary knows which tables are versions of one another. A module-scoped list asks the opened module's
        // dictionary; a wider one spans every module, so versions living apart are still told apart.
        var overloads = scope == SearchScope.CURRENT_MODULE
                ? moduleModel.getMethodNodesDictionary()
                : moduleModel.getAllMethodNodesDictionary();
        // A search that reaches past the module it was asked through answers with tables of other modules, and of
        // other projects — so each of them says where it lives, or nothing could be opened from the answer.
        var locations = scope == SearchScope.CURRENT_MODULE ? null
                : TableModules.ofWorkspaceAddressed(moduleModel);
        var searched = projectDescriptor.getName();

        // What the compilation made of each table — its errors, and whether anything tests it — read once for
        // the whole list rather than worked out again for every row of it.
        var statuses = TableStatuses.of(moduleModel);
        // The descriptor of the project decides what a service exposes. Read it once for the whole list.
        var exposed = ExposedTables.of(projectDescriptor, compiledClassOf(moduleModel));
        // This filter goes first, before the other filters and before the read of a table: it costs the least
        var selectors = query.getExposed()
                .map(asked -> (Predicate<TableSyntaxNode>) table -> asked == exposed.isExposed(table))
                .orElse(table -> true)
                .and(buildTableSelector(query, moduleModel.getPropertyDefinitions()));
        // The module hands its tables over where the compiler read them; a reader looking for one by name is
        // answered by name instead.
        var byName = query.getSort() == TableSort.NAME;
        var read = moduleModel.search(selectors, scope)
                .stream()
                .map(table -> report(locate(summaryTableReader.read(table, overloads), table, locations, searched),
                        table, statuses).exposedWhen(exposed.isExposed(table.getSyntaxNode())));
        var allTables = (byName ? read.sorted(BY_VIEW_NAME) : read).toList();

        long total = allTables.size();

        var content = allTables.stream()
                .skip(page.getOffset())
                .limit(page.getPageSize())
                .toList();

        return PageResponse.of(content, page, total);
    }

    /**
     * Finds a table created by the Tables API, including custom OpenL table types that are hidden from the regular
     * tables list.
     */
    public @Nullable SummaryTableView getCreatedTable(RulesProject project,
                                                      String moduleName,
                                                      @Nullable String tableId,
                                                      String tableName) {
        var moduleModel = openProject(project, moduleName).awaitCompiled();
        if (tableId != null) {
            var createdTable = moduleModel.getTableById(tableId);
            return createdTable == null ? null : summaryTableReader.read(createdTable);
        }
        // A free-form table is shown under a shortened header, so the requested name is matched in the same form the
        // search and the reader produce; for every other kind the name is returned unchanged.
        var displayName = TableSyntaxNodeUtils.str2name(tableName, XlsNodeTypes.XLS_OTHER);
        // The search narrows by substring, and shortening appends a mark the full name does not carry. Only the part
        // both forms share can be searched for, or a name longer than the shortening allows matches neither and a
        // table just written is reported as not created. The exact match below is what tells the two apart.
        var searchedName = displayName.endsWith(SHORTENED_NAME_MARK)
                ? displayName.substring(0, displayName.length() - SHORTENED_NAME_MARK.length())
                : displayName;
        var query = ProjectTableCriteriaQuery.builder().name(searchedName).includeOther(true).build();
        return moduleModel.search(buildTableSelector(query, moduleModel.getPropertyDefinitions()),
                SearchScope.CURRENT_MODULE)
                .stream()
                .map(summaryTableReader::read)
                .filter(table -> table.name.equalsIgnoreCase(tableName) || table.name.equalsIgnoreCase(displayName))
                .findFirst()
                .orElse(null);
    }

    /**
     * How wide the search reaches: what it asks for, or the module it names when it asks for nothing.
     */
    private static SearchScope searchScopeOf(ProjectTableCriteriaQuery query, @Nullable String requestedModule) {
        var asked = query.getScope()
                .orElse(requestedModule == null ? TableSearchScope.PROJECT : TableSearchScope.MODULE);
        return switch (asked) {
            case MODULE -> SearchScope.CURRENT_MODULE;
            case PROJECT -> SearchScope.CURRENT_PROJECT;
            case ALL -> SearchScope.ALL;
        };
    }

    /**
     * Says where a table found by a search lives, so the screen showing it can open it there. The project is named
     * only for a table of another project than the one searched.
     */
    private static SummaryTableView locate(SummaryTableView view,
                                           IOpenLTable table,
                                           @Nullable TableModules modules,
                                           String searched) {
        var located = modules == null ? null : modules.locationOf(table.getUri());
        if (located == null) {
            return view;
        }
        var where = located.seenFrom(searched);
        return view.locatedAt(where.module(), where.projectName(), where.projectId());
    }

    /** The class that the compilation made of the tables in the list, when there is one. */
    private static @Nullable IOpenClass compiledClassOf(ProjectModel model) {
        var compiled = model.getCompiledOpenClass();
        return compiled == null ? null : compiled.getOpenClassWithErrors();
    }

    /** Hangs what the compilation made of a table onto the row that lists it. */
    private static SummaryTableView report(SummaryTableView view, IOpenLTable table, TableStatuses statuses) {
        var uri = table.getUri();
        return view.reported(statuses.errorsOf(uri), statuses.isTested(uri));
    }

    private Predicate<TableSyntaxNode> buildTableSelector(ProjectTableCriteriaQuery query,
            PropertyDefinitions definitions) {
        var tableTypes = query.getKinds()
                .stream()
                .map(OpenLTableUtils.getTableTypeItems().inverse()::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // A kind filter names exactly what takes part, the free-form tables included when it names their kind.
        // Without one, they are left out unless asked for: a table OpenL does not recognize only adds noise to
        // a browsing query.
        Predicate<TableSyntaxNode> selectors;
        if (!tableTypes.isEmpty()) {
            selectors = tsn -> tableTypes.contains(tsn.getType());
        } else if (query.isIncludeOther()) {
            selectors = tsn -> true;
        } else {
            selectors = tsn -> !OpenLTableUtils.isFreeFormTable(tsn);
        }

        if (query.getName().isPresent()) {
            var nameFilter = query.getName().get().toLowerCase(Locale.ROOT);
            selectors = selectors.and(tsn -> {
                var type = XlsNodeTypes.getEnumByValue(tsn.getType());
                var header = tsn.getHeader();
                var displayName = TableSyntaxNodeUtils.str2name(header.getSourceString(), type);
                return displayName.toLowerCase(Locale.ROOT).contains(nameFilter);
            });
        }

        if (CollectionUtils.isNotEmpty(query.getProperties())) {
            // A property is matched against the value the table declares, which the engine holds as the type the
            // property is defined with — a date, a flag, an enumeration. The text the search carries is read as
            // that type first, or a filter on anything but a plain text would match nothing at all.
            var wanted = query.getProperties()
                    .entrySet()
                    .stream()
                    .collect(Collectors.toMap(Map.Entry::getKey,
                            entry -> TablePropertyText.parse(definitions, entry.getKey(),
                                    String.valueOf(entry.getValue()))));
            selectors = selectors.and(new TablePropertiesSelector(wanted));
        }

        if (query.getHeader().isPresent()) {
            selectors = selectors.and(new TableHeaderSelector(query.getHeader().get()));
        }

        // Read last: it is the only filter that reads the table itself, so everything cheaper has narrowed the
        // tables down by the time it runs.
        if (query.getText().isPresent()) {
            selectors = selectors.and(new CellValueSelector(query.getText().get()));
        }

        return selectors;
    }

    /**
     * Open the project's default module and return a non-blocking handle to the
     * resulting {@link ProjectModel} together with its asynchronous compilation
     * job. The project model becomes available immediately; callers that need a
     * compiled model should use {@link ProjectHandle#awaitCompiled()} or wait on
     * {@link org.openl.studio.projects.service.project.compile.CompilationJob#future()}.
     *
     * @param project workspace project to open
     * @return handle exposing the project model and its compilation job
     */
    public ProjectHandle openProject(RulesProject project) {
        return openProject(project, null);
    }

    /**
     * Open a specific module of the given project and return a non-blocking
     * handle.
     *
     * @param project    workspace project to open
     * @param moduleName name of the module to open, or {@code null} to pick the
     *                   first module
     * @return handle exposing the project model and its compilation job
     */
    public ProjectHandle openProject(RulesProject project, @Nullable String moduleName) {
        return openProject(project, moduleName, () -> new NotFoundException(NO_SUCH_MODULE));
    }

    /**
     * Opens a specific module of the given project, refusing a module the project does not declare in the words of
     * the request.
     *
     * @param notFound the refusal of a module name the project does not declare
     */
    private ProjectHandle openProject(RulesProject asRequested,
                                      @Nullable String moduleName,
                                      Supplier<NotFoundException> notFound) {
        var project = openedProjectService.inTurn(asRequested);
        var projectDescriptor = getProjectDescriptor(project);
        var asked = moduleName == null ? moduleAlreadyOpen(projectDescriptor) : moduleName;
        var moduleSelector = projectDescriptor.getModules().stream();
        if (asked != null) {
            moduleSelector = moduleSelector.filter(module -> asked.equals(module.getName()));
        }
        var module = moduleSelector.findFirst().orElse(null);
        if (module == null && moduleName != null) {
            throw notFound.get();
        }
        return openProject(projectDescriptor, project, module);
    }

    /**
     * The module of this project the session already has open, when a request names none.
     *
     * <p>A request that asks nothing about which module it wants is answered about the one the reader is on:
     * opening the project's first module instead would compile it in place of the one being read, and the
     * answer would wait for a compilation it started itself. With none open, the first module is the one to
     * open — it is the request that opens the project.
     *
     * @return the module's name, or {@code null} when the session holds no module of this project
     */
    private @Nullable String moduleAlreadyOpen(ProjectDescriptor projectDescriptor) {
        var open = getWebStudio().getCurrentModule();
        return open != null && open.getProject() != null
                && Objects.equals(open.getProject().getName(), projectDescriptor.getName())
                ? open.getName()
                : null;
    }

    /**
     * Checks the localization files of an opened project, without compiling it.
     *
     * <p>Nothing of the compilation of the session changes: the files are read, together with those of the projects
     * the project depends on, and checked as the first step of a compilation checks them.
     *
     * @param descriptor the descriptor of the project to check
     * @return the warnings about the files
     */
    public List<OpenLMessage> checkLocalization(ProjectDescriptor descriptor) {
        var workspace = new WebStudioWorkspaceDependencyManagerFactory(getWebStudio()).resolveWorkspace(descriptor);
        return ProjectLocalization.check(descriptor, workspace).messages();
    }

    /**
     * The projects of the workspace a project depends on, directly or through others, the nearest first: where a rule
     * looks for a message the project lacks.
     *
     * @param descriptor the descriptor of the project
     * @return the projects, the project itself left out
     */
    public List<ProjectDescriptor> localizationDependenciesOf(ProjectDescriptor descriptor) {
        var workspace = new WebStudioWorkspaceDependencyManagerFactory(getWebStudio()).resolveWorkspace(descriptor);
        return ProjectLocalization.dependenciesOf(descriptor, workspace);
    }

    /**
     * Where each key of the localized messages with a default text is written: the project itself, a project it depends
     * on that gives the key while the project writes it in no language, or no file of the workspace, when a library of
     * the project or another resource gives it.
     *
     * @param model   the model of the project, which keeps the messages it read
     * @return where a key is written, by the key
     */
    private Function<String, MessageKeys.Origin> messageOriginsOf(RulesProject project, ProjectModel model) {
        var messages = localizationMessagesOf(model, getProjectDescriptor(project));
        var ids = dependencyIdsOf(project);
        return key -> {
            if (messages.has(key)) {
                return new MessageKeys.Origin.Here();
            }
            return messages.ownerOf(key)
                    .<MessageKeys.Origin>map(folder -> new MessageKeys.Origin.Dependency(ids.get(folder)))
                    .orElseGet(MessageKeys.Origin.External::new);
        };
    }

    /**
     * The ids of the opened projects a project depends on, directly or through others, by the folder each is opened
     * in, so a text one of them gives leads to it.
     *
     * @return the ids by the folder
     */
    public Map<Path, String> dependencyIdsOf(RulesProject project) {
        var ids = new LinkedHashMap<Path, String>();
        var seen = new HashSet<RulesProject>();
        var pending = new ArrayDeque<>(projectDependencyResolver.getProjectDependencies(project));
        while (!pending.isEmpty()) {
            var next = pending.poll();
            if (seen.add(next) && next.isOpened()) {
                ids.put(getProjectDescriptor(next).getProjectFolder(), next.getProjectId().value());
                pending.addAll(projectDependencyResolver.getProjectDependencies(next));
            }
        }
        return ids;
    }

    /**
     * The history of a project with the id of the source project of each revision that a copy wrote.
     *
     * <p>A copy names its source by name, in its comment {@code Copied from: <name>.}; the id is that of the project
     * of that name the user sees, so the Revisions tab can link it.
     */
    public PageResponse<ProjectRevision> withCopySources(RulesProject project, PageResponse<ProjectRevision> history) {
        var content = history.getContent();
        if (content == null || content.stream().allMatch(revision -> revision.commentParts() == null)) {
            return history;
        }
        var linked = content.stream()
                .map(revision -> revision.commentParts() == null ? revision : revision.toBuilder()
                        .sourceProjectId(idOfCopySource(project, revision.commentParts().get(1)))
                        .build())
                .toList();
        return new PageResponse<>(linked, history.getPageNumber(), history.getPageSize(), history.getTotal());
    }

    /**
     * The id of the project of the given name that a copy names as its source.
     *
     * <p>The project of that name in the repository of the copy is taken, or else the only project of that name the
     * user sees in another repository.
     *
     * <p>A name no project the user sees carries, or one that several projects in the chosen repositories carry,
     * names no project, so {@code null} is returned.
     */
    private @Nullable String idOfCopySource(RulesProject copy, String name) {
        var named = getUserWorkspace().getProjectsByName(name, false);
        var repository = copy.getRepository().getId();
        var near = named.stream().filter(project -> repository.equals(project.getRepository().getId())).toList();
        var candidates = near.isEmpty() ? List.copyOf(named) : near;
        return candidates.size() == 1 ? candidates.getFirst().getProjectId().value() : null;
    }

    /**
     * The descriptor the engine resolved for the project: its modules are the workbooks the declarations and
     * the wildcards came to, not the declarations themselves.
     */
    public ProjectDescriptor getProjectDescriptor(RulesProject project) {
        var projectDescriptor = findProjectDescriptor(project);
        if (projectDescriptor == null) {
            throw new NotFoundException("project.identifier.message");
        }
        return projectDescriptor;
    }

    /**
     * The descriptor the engine resolved for the project, as {@link #getProjectDescriptor} gives it, or {@code null}
     * when the session resolves no project in its folder, such as a folder whose {@code rules.xml} was deleted.
     */
    @Nullable ProjectDescriptor findProjectDescriptor(RulesProject project) {
        return findProjectDescriptor(getWebStudio(), project);
    }

    /** The descriptor as the given session resolves it, on a thread that may have no request to find the session by. */
    private static @Nullable ProjectDescriptor findProjectDescriptor(WebStudio webstudio, RulesProject project) {
        if (!project.isOpened()) {
            throw new ConflictException("project.not.opened.message");
        }
        var projectName = project.getName();
        if (project.isLocalOnly() && !project.isReadOnly()) {
            // The case when in local project is not linked to any design repository,
            // so project name is may not equal to it is business name.
            // In that case we should resolve project descriptor manually. and get real project name from it.
            var localWorkspace = webstudio.getUserWorkspace().getLocalWorkspace();
            var repoRoot = localWorkspace.getRepository(project.getRepository().getId()).getRoot();
            var folder = repoRoot.resolve(project.getFolderPath());
            try {
                var pd = ProjectResolver.getInstance().resolve(folder);
                if (pd == null) {
                    return null;
                }
                projectName = pd.getName();
            } catch (ProjectResolvingException e) {
                // If project descriptor cannot be resolved, then we cannot open project and get model.
                // Usually it means that project folder is corrupted or has invalid structure.
                // User can do nothing with such project until the problem is fixed, so we should not silently ignore that error and return null.
                throw RuntimeExceptionWrapper.wrap(e);
            }
        }

        return webstudio.getProjectByName(project.getRepository().getId(), projectName);
    }

    /**
     * Starts a module's compilation and answers at once.
     *
     * <p>Opening the module is what compiles it, and on a large project that takes minutes. The work is handed to a
     * background thread so the caller is not held for it; how far the compilation has come is reported on the
     * project's status channel, which names every module as it finishes.
     *
     * @param project    project owning the module
     * @param moduleName module to compile
     * @param reset      compile it again from the workbook, dropping what was compiled before
     */
    public void compileModule(RulesProject project, String moduleName, boolean reset) {
        // The work runs on a thread of its own, where a client-scoped bean cannot be resolved. The studio is
        // looked up here, while the request still holds the session, and the work carries it along. The
        // compilation job is not carried at all: asking the session's registry for one from such a thread fails,
        // and a read of the project status adopts a compilation started this way the moment it is asked about it.
        var webStudio = getWebStudio();
        requireDeclaredModule(webStudio, project, moduleName);
        if (reset) {
            // Asking for the module to be built afresh is the manual compilation Verify stands for: with
            // automatic compilation off nothing else builds a module that has been written to. A read that
            // only asks for what is there — the screen re-reading a table it has just written — is not that,
            // and must not compile the module the setting says to leave alone.
            webStudio.invokeManualCompile();
        }
        moduleCompilationLauncher.launch(webStudio, project.getProjectId(), moduleName, () -> {
            // The project may have been switched to another branch while the work waited for its turn, and that branch
            // may declare other modules.
            var current = webStudio.takeTurn(project);
            var module = requireDeclaredModule(webStudio, current, moduleName);
            var moduleModel = webStudio.getModel();
            // Opening a module already open compiles nothing, so a request to build it once more has to say so:
            // the dependencies are dropped and the module is built from the workbook. A compilation the reader
            // stopped leaves the module where it got to, and asking for it again is the same request.
            //
            // It is done before the module is opened: opening it first would compile it, and the reset would
            // then throw that away and compile it a second time.
            //
            // A session holding no project — and one whose model is not built yet — has nothing compiled to
            // drop, and the open below reads the workbook anyway, which is what a reset asks for. Resetting
            // such a session has no project to name the module's history folder after, and fails.
            var holdsProject = moduleModel != null && webStudio.getCurrentProject() != null;
            if (holdsProject && (reset || moduleModel.isCompilationCancelled())) {
                try {
                    moduleModel.reset(ReloadType.RELOAD, module);
                } catch (Exception e) {
                    throw RuntimeExceptionWrapper.wrap(e);
                }
            }
            openModule(webStudio, current, module.getProject(), module);
        });
    }

    /** The module of the name that the project declares, resolved in the given session. */
    private static Module requireDeclaredModule(WebStudio webStudio, RulesProject project, String moduleName) {
        var descriptor = findProjectDescriptor(webStudio, project);
        if (descriptor == null) {
            throw new NotFoundException("project.identifier.message");
        }
        return descriptor.getModules()
                .stream()
                .filter(declared -> moduleName.equals(declared.getName()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException(NO_SUCH_MODULE));
    }

    /**
     * Tells the compilation of the given module to stop.
     *
     * <p>Compiling a large project takes minutes, and a reader who no longer wants to wait asks for it to stop
     * rather than sitting it out. The module being compiled at this moment is finished — a module cannot be
     * abandoned halfway — and nothing after it is started, so this answers at once.
     *
     * <p>A compilation that has not begun, because another project is at work or all threads are busy, is dropped.
     *
     * <p>Nothing else is stopped when the session has moved on to another module, or to a module of the same name in
     * another project or branch: what it compiles now is what that module asked for. What was compiled before the
     * stop stays readable, and the next request to compile the module builds it from the workbook.
     *
     * @param project    project owning the module
     * @param moduleName module whose compilation is to stop
     */
    public void cancelModuleCompilation(RulesProject project, String moduleName) {
        var webStudio = getWebStudio();
        webStudio.cancelLaunched(project.getProjectId(), moduleName);
        var currentModule = webStudio.getCurrentModule();
        if (currentModule == null || !moduleName.equals(currentModule.getName()) || !holds(webStudio, project)) {
            return;
        }
        var moduleModel = webStudio.getModel();
        if (moduleModel != null) {
            moduleModel.cancelCompilation();
        }
    }

    /** Whether the project the session has open is the given one, on the branch it is asked on. */
    private static boolean holds(WebStudio webStudio, RulesProject project) {
        var current = webStudio.getCurrentProject();
        return current != null && Objects.equals(current.getProjectId(), project.getProjectId())
                && Objects.equals(current.getBranch(), project.getBranch());
    }

    /** Opens a module in the session. The caller has taken the turn of the project. */
    private static ProjectModel openModule(WebStudio webStudio, RulesProject project,
                                           ProjectDescriptor projectDescriptor, Module module) {
        webStudio.init(project.getRepository().getId(),
                project.getBranch(),
                projectDescriptor.getName(),
                module.getName());
        return webStudio.getModel();
    }

    private ProjectHandle openProject(ProjectDescriptor projectDescriptor, RulesProject project, @Nullable Module module) {
        if (module == null) {
            throw new NotFoundException("project.identifier.message");
        }
        var moduleModel = openModule(getWebStudio(), project, projectDescriptor, module);
        return ProjectHandle.of(moduleModel, getCompilationJobRegistry().acquire(project.getProjectId(),
                moduleModel));
    }

    /**
     * Reads a table in the shape its kind gives it.
     *
     * <p>A table no reader takes — a kind without a shape of its own, a table written as a header alone, which
     * has no body to shape it by, a Data or Test table whose records are not a row each, a Spreadsheet with a merged
     * cell under its header, a lookup with a column of values over several sheet columns, or a SmartRules table with
     * a column over more than two — is read as the grid it is.
     *
     * @param project    project owning the table
     * @param moduleName module to read the table in, or null for the project's own
     * @return table data
     */
    public TableView getTable(RulesProject project, String tableId, @Nullable String moduleName) {
        var context = getOpenLTableInModule(project, tableId, moduleName);
        var table = context.table();
        var reader = readers.stream()
                .filter(r -> r.supports(table))
                .findFirst()
                .orElse(null);
        var tableView = reader != null ? reader.read(table) : rawTableReader.read(table);
        return described(tableView, context);
    }

    /**
     * Says on a table's view what the module knows about it beyond its cells.
     *
     * <p>Done for every way of reading a table — a screen reads the same table as a grid or as the shape its
     * kind gives it, and what the compiler made of it does not change with the reader asked for it.
     */
    private <T extends TableView> T described(T view, OpenLTableContext context) {
        view.version = context.table().getVersion();
        view.messages = mapMessages(context);
        // Said here rather than by the reader: what makes a table partial is where its cells sit in the
        // workbook, which the module knows and the table itself does not.
        if (context.module().isTablePart(context.table().getUri())) {
            view.partial = Boolean.TRUE;
        }
        return view;
    }

    /**
     * What the reader may do with the table beyond reading it: run it, and how far a run of it may reach.
     *
     * <p>Answered where a screen asks for it: working it out reads what the compiler said about the table and,
     * for a test, about the rules it exercises — worth doing for the table on screen, not for every read.
     *
     * @param project    project owning the table
     * @param tableId    table being asked about
     * @param moduleName module the table is read through
     * @return whether the table can be run, and how far
     */
    public TableRunState getTableRunState(RulesProject project, String tableId, @Nullable String moduleName) {
        var context = getOpenLTableInModule(project, tableId, moduleName);
        return tableRunStateService.of(context.module(), context.table());
    }

    /**
     * The stack trace behind a compilation message, read only when a reader asks for it.
     *
     * <p>A trace runs to thousands of characters and most messages are read without one, so it is left out of
     * the messages themselves and fetched for the one message that is opened.
     *
     * @param project    project the message was raised in
     * @param messageId  message being asked about
     * @param moduleName module the message is read through, or {@code null} for the project as a whole
     * @return the trace, or {@code null} when the message carries none
     */
    public @Nullable String getMessageStacktrace(RulesProject project, long messageId, @Nullable String moduleName) {
        return openProject(project, moduleName).project().getCompilationStatus().getStacktrace(messageId);
    }

    private List<DetailedMessageDescription> mapMessages(OpenLTableContext context) {
        return detailedMessageDescriptionMapper.mapSorted(context.getMessages(), context.module());
    }

    /**
     * Get a window of a table in raw format: the {@code maxRows} rows starting at {@code startRow} and,
     * optionally, each cell's Excel style and the roles of the cells of the table.
     * <p>
     * The window lets a caller page through a large table in slices. Cell addresses stay absolute, and
     * {@code totalRows} is set whenever the window omits rows.
     *
     * @param read       the window of rows to return, and whether to attach each cell's Excel style and the roles of
     *                   the cells, and what the compiler knows about each cell. The modules of the read are those of
     *                   the module the table is read through
     * @param moduleName the module to read the table through, or {@code null} for the one that holds it
     * @return raw table data, with {@code totalRows} set when the window omits rows
     */
    public RawTableView getTableRaw(RulesProject project, String tableId, RawTableRead read,
            @Nullable String moduleName) {
        var context = getOpenLTableInModule(project, tableId, moduleName);
        var tableView = rawTableReader.read(context.table(), read.toBuilder()
                .modules(TableModules.ofWorkspaceAddressed(context.module()))
                // The keys of msg calls are told with the meta info of the cells only.
                .messages(read.withMetaInfo()
                        ? MessageKeys.of(context.module(), () -> messageOriginsOf(project, context.module()))
                        : MessageKeys.none())
                .build());
        // Only a screen drawing the cells has anything to do with where they sit, so only the grid is told.
        tableView.layout = TableLayouts.of(context.module(), context.table());
        return described(tableView, context);
    }

    /**
     * Get a table's name, kind and its own properties, without reading the body.
     * <p>
     * The copy dialog prefills the copy's name and properties from this, so a table of any size is read cheaply. A table
     * whose header leaves its name out, such as a Conditions table headed by its keyword alone or a Test table naming
     * only the table it calls, is reported with an empty name.
     *
     * @return the table's name, kind and defined properties
     */
    public TablePropertiesView getTableProperties(RulesProject project, String tableId) {
        var context = getOpenLTable(project, tableId);
        var table = context.table();
        var summary = summaryTableReader.read(table);
        // A header that leaves the name out names no table: the dialog then leaves the name to the author instead of
        // offering the keyword or the table a test calls.
        var name = TableHeaderNames.isUnnamed(table.getSyntaxNode()) ? "" : summary.name;
        return new TablePropertiesView(name, summary.kind, tablePropertiesService.read(table),
                tableVersionService.describe(table, context.module().getTableSyntaxNodes()));
    }

    /**
     * Get the modules the project declares.
     *
     * <p>One entry per module, patterns already resolved to the files they matched.
     *
     * @return declared modules
     */
    public List<ModuleViewModel> getModules(RulesProject project) {
        return getProjectDescriptor(project).getModules()
                .stream()
                .filter(module -> module.getName() != null)
                .map(module -> ModuleViewModel.module(module.getName(), module.getRulesRootPath()))
                .toList();
    }

    /**
     * The properties a table of the project may carry: the built-in ones and the business properties the project
     * declares.
     *
     * @param project   project whose properties are read
     * @param tableType public table kind, or {@code null} for every property
     */
    public List<PropertyDefinitionView> getProperties(RulesProject project, @Nullable String tableType) {
        return metadataService.getProperties(tableType, propertyModelOf(project));
    }

    /**
     * The business properties of a project. A project with no folder {@code business-properties}, of its own or
     * of a project it depends on, is not opened for the answer: its properties are the built-in ones.
     *
     * <p>A closed project answers with the built-in properties, as it did before a project could declare its own:
     * its folder is not on the disk to be read.
     */
    private PropertyModel propertyModelOf(RulesProject project) {
        if (!project.isOpened()) {
            return PropertyModel.builtIn();
        }
        var descriptor = getProjectDescriptor(project);
        if (descriptor.getModules().isEmpty()) {
            return PropertyModel.builtIn();
        }
        var noDependencies = descriptor.getDependencies() == null || descriptor.getDependencies().isEmpty();
        if (noDependencies && !Files.isDirectory(descriptor.getProjectFolder().resolve(BusinessProperties.FOLDER))) {
            return PropertyModel.builtIn();
        }
        return openProject(project).project().getPropertyModel();
    }

    /**
     * The datatypes and vocabularies the rules of the project may name, as the compiler resolved them.
     *
     * <p>The answer waits for the project to compile. A project declaring no module names no type.
     *
     * @param project project whose types are read
     * @return the types, by name
     */
    public List<ProjectTypeView> getTypes(RulesProject project) {
        if (getProjectDescriptor(project).getModules().isEmpty()) {
            return List.of();
        }
        return metadataService.getTypes(openProject(project).awaitCompiled());
    }

    /**
     * Get the worksheets of one module.
     *
     * @return worksheets of the module's workbook
     */
    public List<String> getModuleSheets(RulesProject project, String moduleName) {
        var module = getProjectDescriptor(project).getModules()
                .stream()
                .filter(declared -> moduleName.equals(declared.getName()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException(NO_SUCH_MODULE));
        return metadataService.getSheets(project, module.getRulesRootPath());
    }

    /**
     * What the table says about itself besides its cells: its name and the properties that apply to it.
     *
     * <p>The properties include those the table inherits from the properties table of its module or category,
     * each saying where it came from — which is what a reader needs when the table's header is not shown.
     *
     * @param project    project owning the table
     * @param tableId    table to describe
     * @param moduleName module the table is asked for through, so the answer is ready once that module is
     *                   compiled
     * @return the table's details
     */
    public TableDetailsView getTableDetails(RulesProject project, String tableId, @Nullable String moduleName) {
        return tableDetailsService.read(getOpenLTableInModule(project, tableId, moduleName).table());
    }

    /**
     * How the cells of a window of a table are written: the ways of entering a value the table needs, and which
     * cell asks for which.
     *
     * <p>Read once, when a screen starts editing a table, rather than cell by cell as the user moves through it:
     * the answer describes the whole window the table was read as, so no further request is made while editing.
     *
     * <p>Asking this is taking the table up to write it, and that is where the project is reserved for the
     * reader — as the old editor reserved it on its own Edit. Nothing else says when editing begins: an edit is
     * made on screen and reaches the workbook only when the reader saves, and until then a second reader would
     * be offered the same table, write over it, and one of the two would lose the work they had already saved.
     * So the project is held from here until the reader puts the table down, and while it is held its tables
     * are read-only to everybody else.
     *
     * <p>Which is why the table is resolved as a write resolves it. A table that cannot be written — one
     * gathered from several partial tables, or one belonging to a project this one depends on — is refused
     * here, rather than answered with editors and then refused the first write made through them, having held
     * a project that was never the one the table is written in.
     *
     * @param project    project owning the table
     * @param tableId    table to read
     * @param startRow   zero-based index of the first row to look at, or {@code null} for the top
     * @param maxRows    how many rows from {@code startRow} to look at, or {@code null} for all of them
     * @param moduleName module the table is asked for through, so the answer is ready once that module is
     *                   compiled
     * @return the editors the table needs and the cells that ask for them
     * @throws ConflictException when the project is held by another user
     */
    @LockForEditing
    public TableEditorsView getTableEditors(RulesProject project, String tableId, @Nullable Integer startRow,
            @Nullable Integer maxRows, @Nullable String moduleName) {
        var context = getWritableTable(project, tableId, moduleName);
        var module = context.module().getCompiledOpenClass();
        return tableEditorsReader.read(context.table(), startRow, maxRows,
                CellConstants.of(module == null ? null : module.getOpenClassWithErrors()));
    }

    /**
     * Puts a table down again: the reader has stopped editing it.
     *
     * <p>The reservation the project was taken up under is given back, but only where there is nothing left to
     * protect. A project holding changes of its own — a table saved into the workspace and not yet committed —
     * keeps it, because that is what the lock is for: another user must not write the same project while those
     * changes are waiting to be saved. This is the rule the old editor released on, where
     * {@code TableBean.tryUnlock} let a lock go only {@code if (!currentProject.isModified())}.
     *
     * <p>Nothing else is touched. A lock another user holds is theirs, so an editor closing — whatever the
     * reader is allowed to do elsewhere — can never take a project away from the user working in it. Breaking
     * such a lock is the Unlock action on the project, and an administrator's.
     *
     * <p>Asked of a project this user never took up, or one under no lock at all, it does nothing and says
     * nothing: the editor sends it on every close, including one that was refused a moment ago.
     *
     * @param project project whose table is being put down
     */
    public void stopEditing(RulesProject project) throws ProjectException {
        // Asked in that order on purpose: what the workspace holds is known without a word to the lock engine,
        // and the editor sends this on every close — including the closes that keep the lock anyway. Whose the
        // lock is, is then the release's own business: releaseMyLock lets go of one of this user's and leaves
        // anybody else's where it is, which the bare unlock beneath it would not.
        if (!project.isModified()) {
            project.releaseMyLock();
        }
    }

    /**
     * The tests and runs that exercise the given table.
     *
     * <p>Each is a table of its own, named by the id the Tables API addresses it by, so the screen showing them can
     * open one as it opens any other table — and each says where it is written, because a test need not live in
     * the module it exercises, nor even in this project.
     *
     * @param project project owning the table
     * @param tableId table the tests are asked about
     * @return the tests and runs covering it, by name
     */
    public List<TableTestView> getTableTests(RulesProject project, String tableId, @Nullable String moduleName) {
        var context = getOpenLTableInModule(project, tableId, moduleName);
        var tests = context.module().getTestAndRunMethods(context.table().getUri());
        if (tests.length == 0) {
            return List.of();
        }
        var modules = TableModules.ofWorkspaceAddressed(context.module());
        return Arrays.stream(tests)
                .map(test -> {
                    var node = (TableSyntaxNode) test.getInfo().getSyntaxNode();
                    var where = modules.locationOf(node.getUri());
                    return TableTestView.builder()
                            .id(node.getId())
                            .name(TableSyntaxNodeUtils.getTestName(test))
                            .info(ProjectHelper.getTestInfo(test))
                            .module(where == null ? null : where.module())
                            .project(where == null ? null : where.projectName())
                            .projectId(where == null ? null : where.projectId())
                            .build();
                })
                .sorted(Comparator.comparing(TableTestView::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * The tables the given test or run table exercises.
     *
     * <p>A test is written against a table of its own project or of one it depends on, so each answer says where
     * it lives — the screen showing it opens it there, as it opens any other table. A table written in several
     * versions is tested in all of them at once, and each version is answered under the name that tells it from
     * the others.
     *
     * <p>Any other kind of table exercises nothing and is answered with an empty list.
     *
     * @param project    project owning the table
     * @param tableId    the test or run table the targets are asked about
     * @param moduleName module the table is asked for through
     * @return the tables it exercises, in the order the engine holds them
     */
    public List<TableTargetView> getTableTargets(RulesProject project, String tableId, @Nullable String moduleName) {
        var context = getOpenLTableInModule(project, tableId, moduleName);
        // While only the opened module is compiled, its own methods are the ones to look the test up among.
        var openedModuleOnly = !context.module().isProjectCompilationCompleted();
        var targets = OpenLTableLogic.getTargetTables(context.table(), context.module(), openedModuleOnly);
        if (targets.isEmpty()) {
            return List.of();
        }
        var modules = TableModules.ofWorkspaceAddressed(context.module());
        return targets.stream()
                .map(target -> {
                    var where = modules.locationOf(target.uri());
                    return TableTargetView.builder()
                            .id(target.id())
                            .name(target.name())
                            .dimensions(target.dimensions())
                            .module(where == null ? null : where.module())
                            .project(where == null ? null : where.projectName())
                            .projectId(where == null ? null : where.projectId())
                            .build();
                })
                .toList();
    }

    private OpenLTableContext getOpenLTable(RulesProject project, String tableId) {
        return getOpenLTable(project, tableId, false);
    }

    /**
     * Resolve a table that is asked for through one named module.
     *
     * <p>Opening the module compiles it, so the table is there to be read as soon as that is done — the modules
     * after it are of no interest to the answer and are not waited for.
     *
     * <p>A table that module does not hold is not found. Answering with it from wherever else it lives would draw
     * one module's table on another module's screen, under the wrong tree and the wrong actions — and a link that
     * named the wrong module would look as if it worked. Asked without a module, the lookup spans the project as
     * it always has.
     */
    private OpenLTableContext getOpenLTableInModule(RulesProject project, String tableId,
                                                    @Nullable String moduleName) {
        if (moduleName == null) {
            return getOpenLTable(project, tableId, false);
        }
        var moduleModel = openProject(project, moduleName).project();
        var table = StaleTableIds.tableOf(moduleModel, tableId);
        if (table == null || !moduleModel.holdsTable(table.getUri())) {
            throw new NotFoundException("table.in.module.message", moduleName);
        }
        return new OpenLTableContext(table, moduleModel);
    }

    /**
     * The writer of the table, which stamps the edit and knows the compiled module of the table.
     *
     * @throws BadRequestException when the table is written in the shape of its kind, while it is read as a grid
     */
    private TableWriter<? extends TableView> editWriter(OpenLTableContext context, String tableType) {
        requireShapedRead(context.table(), tableType, readers);
        var writer = tableWritersFactory.getTableWriter(context.table(), tableType);
        writer.stampEditWith(systemPropertiesService.onEdit());
        writer.setCompiledModule(context.module().compiledModuleOf(context.table().getSyntaxNode()));
        return writer;
    }

    /**
     * Refuses a write in the shape of a table kind to a table that is read as the grid it is.
     *
     * <p>A table no reader takes is read as a grid, because its cells do not sit where the shape of its kind names
     * them. Writing that shape back would put the values into the wrong cells, so such a table is written as a
     * grid only.
     *
     * @param tableType the type of the view the table is written in
     * @param readers   the readers that give a table the shape of its kind
     * @throws BadRequestException when the view is not a grid and no reader takes the table
     */
    static void requireShapedRead(IOpenLTable table, String tableType,
                                  List<? extends EditableTableReader<?, ?>> readers) {
        if (!RawTableView.TABLE_TYPE.equals(tableType)
                && readers.stream().noneMatch(reader -> reader.supports(table))) {
            throw new BadRequestException("table.view.not-supported.message",
                    new Object[]{tableType, RawTableView.TABLE_TYPE});
        }
    }

    /**
     * Resolve a table that is about to be written, through the module it is written in.
     *
     * <p>Opening that module compiles it and nothing after it, so the write starts as soon as the module it
     * touches is ready. Asked without a module, the table is looked for across the project — which waits for
     * every module of it to compile, minutes on a project of any size, for a write that needs one of them.
     *
     * @param project    project owning the table
     * @param tableId    table to write to
     * @param moduleName module the table is written in, or {@code null} to look across the project
     * @return the table and the model it was resolved through
     */
    private OpenLTableContext getWritableTable(RulesProject project, String tableId, @Nullable String moduleName) {
        var context = moduleName == null
                ? getOpenLTable(project, tableId, true)
                : getOpenLTableInModule(project, tableId, moduleName);
        GeneratedTables.refuseAction(context.module(), context.table());
        // A table gathered from several partial tables is drawn from cells that do not sit together, and the
        // grid it is read through holds no place to write back into. Refused here, where every write resolves
        // its table, rather than left to fail on the grid itself. The parts of a Markdown table are files, changed
        // as text.
        if (context.module().isTablePart(context.table().getUri())) {
            throw new BadRequestException(MarkdownTables.isMarkdown(context.table())
                    ? "table.markdown.partial.message"
                    : "table.partial.message");
        }
        return context;
    }

    /**
     * Runs a write of a table, and has the module built from its workbook again when the write is refused.
     *
     * <p>Runs on its own: a write waits here for the one before it to have written its file, because two of
     * them inside one workbook tear it apart — see {@link WorkbookWrites}.
     *
     * <p>A refused write stops part-way. Nothing of it reaches the disk, but what it had already changed stays in
     * the workbook the session holds, where every request that follows would read it — and be judged against it:
     * a cell cleared by a write that was then refused makes the next write look as if it emptied the line.
     * Building the module again from the disk is what puts the session back where the refusal found it.
     *
     * <p>The module is compiled again at once, as a refresh compiles it. Until then the screens following it would
     * be told nothing about it: neither how it compiles, nor that another program changed its files.
     *
     * @param write the write to run
     * @return whatever the write answers
     */
    private <T> T writing(Supplier<T> write) {
        return writing(write, this::compileFromDisk);
    }

    /** Has the module open built from its workbooks again, and compiled at once. */
    private void compileFromDisk(WebStudio studio) {
        studio.rebuildCurrentModule();
        var project = studio.getCurrentProject();
        var module = studio.getCurrentModule();
        if (project != null && module != null) {
            compileModule(project, module.getName(), false);
        }
    }

    /**
     * Runs a write of a table that is based on the version of the table the client read, as {@link #writing(Supplier)}
     * runs a write.
     *
     * <p>The version is compared once the write's turn has come. A written table takes a new version at once, even
     * when the module is not compiled again after the write, so a write queued behind another write of the same
     * table is compared with what that write left. A write based on another version is refused before anything is
     * written: the table changed since the client read it, on disk or through another client, and the write would
     * overwrite that change. A write that names no version is not compared. A write refused so has changed nothing,
     * and the module is not built again.
     *
     * @throws PreconditionFailedException when the table has another version than the one the client read
     */
    private <T> T writing(OpenLTableContext context, @Nullable String expectedVersion, Supplier<T> write) {
        return writing(() -> {
            var table = context.table();
            if (expectedVersion != null && !expectedVersion.equals(table.getVersion())) {
                throw new PreconditionFailedException("table.changed.since.read.message");
            }
            var written = write.get();
            table.markWritten();
            return written;
        });
    }

    /**
     * Runs a write of the workbooks of the session, and reads them again as the recovery says when the write is
     * refused. The recovery runs before the next write may start, so it never reads a workbook another write is
     * changing.
     */
    private <T> T writing(Supplier<T> write, Consumer<WebStudio> recovery) {
        var studio = getWebStudio();
        return studio.getWorkbookWrites().writing(() -> {
            try {
                return write.get();
            } catch (PreconditionFailedException refused) {
                // Refused before anything was written: the workbook the session holds is as it was
                throw refused;
            } catch (RuntimeException refused) {
                // Read again now, not when the reader next asks for it: what the session holds is a workbook no
                // author wrote, and every request that follows would be judged against it.
                recovery.accept(studio);
                throw refused;
            }
        });
    }

    /**
     * Resolve a table by id. When {@code editable} is set, a table that belongs to a dependency project is
     * rejected: it can be rendered read-only, but writing it here would mutate another project's source while
     * only the current project is locked and ACL-checked.
     */
    private OpenLTableContext getOpenLTable(RulesProject project, String tableId, boolean editable) {
        var moduleModel = openProject(project).awaitCompiled();
        var table = StaleTableIds.tableOf(moduleModel, tableId);
        if (table == null) {
            throw new NotFoundException("table.message");
        }
        var tableUri = table.getUri();
        var module = moduleModel.getModuleInfo();
        if (!module.containsTable(tableUri)) {
            var pd = getProjectDescriptor(project);
            var owningModule = CollectionUtils.findFirst(pd.getModules(), module1 -> module1.containsTable(tableUri));
            // A table in another module of this project needs that module opened so its listeners and hooks
            // function. A table from a dependency project belongs to no module of this project; it was already
            // resolved across dependencies and carries its grid, so it is rendered as-is (read-only view) — but it
            // cannot be edited here, where the lock and the ACL check apply to the current project, not its owner.
            if (owningModule != null) {
                moduleModel = openProject(pd, project, owningModule).awaitCompiled();
                table = moduleModel.getTableById(table.getId());
                if (table == null) {
                    throw new NotFoundException("table.message");
                }
            } else if (editable) {
                throw new NotFoundException("table.message");
            }
        }
        return new OpenLTableContext(table, moduleModel);
    }

    /**
     * Update table
     *
     * @param tableView new table data
     * @return table id after the write; differs from the id the table had when the write renamed it or changed its
     * {@code id} property
     * @throws ConflictException if the project is held by another user
     */
    @LockForEditing
    public String updateTable(RulesProject project, String tableId, EditableTableView tableView,
            @Nullable String moduleName, @Nullable String expectedVersion) {
        var context = getWritableTable(project, tableId, moduleName);
        var writer = editWriter(context, tableView.getTableType());
        return renamed(context,
                writing(context, expectedVersion, () -> tableWriterExecutor.executeWrite(writer, tableView)));
    }

    /**
     * Append new lines to table
     *
     * @param tableView lines to append
     * @return table id after the append, which keeps the id the table had
     * @throws ConflictException if the project is held by another user
     */
    @LockForEditing
    public String appendTableLines(RulesProject project,
                                   String tableId,
                                   AppendTableView tableView,
                                   @Nullable String moduleName,
                                   @Nullable String expectedVersion) {
        var context = getWritableTable(project, tableId, moduleName);
        var writer = editWriter(context, tableView.getTableType());
        return renamed(context,
                writing(context, expectedVersion, () -> tableWriterExecutor.executeAppend(writer, tableView)));
    }

    /**
     * Apply raw-source edits to a table as one change.
     * <p>
     * The table is always handled in the raw format regardless of its type. The concrete edits (append, insert or
     * delete a row or a column, update a cell, merge or unmerge a range) are carried by the actions and applied in
     * the order they are given, each seeing the table as the previous one left it. The workbook is saved once, after
     * the last of them.
     *
     * @param actions the edits to apply, in order
     * @return table id after the edits; differs from the id the table had when the edits renamed it or changed its
     * {@code id} property
     * @throws ConflictException if the project is held by another user
     */
    @LockForEditing
    public String editTableSource(RulesProject project,
                                  String tableId,
                                  List<RawTableSourceAction> actions,
                                  @Nullable String moduleName,
                                  @Nullable String expectedVersion) {
        var context = getWritableTable(project, tableId, moduleName);
        MarkdownTables.refuseStyle(context.table(), actions);
        var writer = editWriter(context, RawTableView.TABLE_TYPE);
        return renamed(context,
                writing(context, expectedVersion, () -> tableWriterExecutor.executeSourceAction(writer, actions)));
    }

    /**
     * Formats every table of every Excel file of the project with the OpenL table style.
     *
     * <p>Every module is formatted, so the project is compiled whole first when it is not: a project compiled only in
     * part, such as one whose module compiles alone, and a project with a workbook written to since it was compiled
     * ({@link ProjectModel#isWrittenSinceCompiled()}), whose module is built from its workbooks again. A project whose
     * compilation the reader stopped is refused.
     *
     * <p>A table of a project this one depends on is left as it is, as is a table of the type Other and a table of an
     * {@code .xls} workbook, and a table of a Markdown module, which keeps no formatting: OpenL Studio draws its look
     * alone. A table gathered from several partial tables is left as it is too, and named among the skipped ones. No
     * value is changed.
     *
     * <p>Each workbook formatted is saved once, without the cell formats and the named styles no cell uses any more.
     * It keeps the change in the local history of its module, and the project is marked modified, as an edit of a
     * table of the module does.
     *
     * <p>A formatting that fails saves no workbook, and every module of the project is read from its file again. The
     * workbooks are saved one after another: a workbook that cannot be saved stops the formatting, and the workbooks
     * saved before it stay formatted.
     *
     * @param project project to format
     * @return the tables formatted and the tables left as they are, by their identifiers
     * @throws ConflictException if the project is held by another user, or its compilation was stopped
     */
    @LockForEditing
    public TableFormatResultView formatProject(RulesProject project) {
        var model = compiledWhole(compiledAsWritten(project, openProject(project).awaitCompiled()));
        var modules = getProjectDescriptor(project).getModules();
        var formatted = new ArrayList<IOpenLTable>();
        var skipped = new ArrayList<String>();
        for (var node : model.getAllTableSyntaxNodes()) {
            var table = new TableSyntaxNodeAdapter(node);
            var owner = TableRegionLayout.formats(table) && !MarkdownTables.isMarkdown(table)
                    ? CollectionUtils.findFirst(modules, module -> module.containsTable(node.getUri()))
                    : null;
            if (owner != null) {
                if (GridTableUtils.isAssembledFromParts(table.getGridTable())) {
                    skipped.add(node.getId());
                } else {
                    formatted.add(table);
                    // The other modules of the project are compiled as dependencies of the one open, and nothing
                    // listens to their workbooks: the workbook of each table is listened to, as the open module's are.
                    model.initProjectHistory(node, owner);
                }
            }
        }
        // A write refused halfway may have changed the workbooks of other modules too: every module is read again.
        var written = writing(() -> formatAll(formatted), studio -> studio.reset(project.getProjectId()));
        return new TableFormatResultView(written, skipped);
    }

    /**
     * Formats the Excel files an upload wrote into a project opened in OpenL Studio, with the OpenL table style.
     *
     * <p>The upload is compiled as any upload is, and its {@code .xlsx} workbooks are formatted and saved again in the
     * working copy. The compile of the module open in the session answers for an upload of its own workbook, as Update
     * writes it; any other upload has the project compiled whole. Nothing is done while tables are not formatted on
     * save, for an upload that holds no {@code .xlsx} file, for a project whose compilation the reader stopped, and for
     * a project closed or switched to another branch meanwhile: its uploaded workbooks stay as uploaded.
     *
     * @param project  the project the upload wrote into, opened
     * @param uploaded the uploaded files, by their paths relative to the project
     */
    public void formatUploaded(RulesProject project, Collection<String> uploaded) {
        if (uploadFormatting.formats(uploaded)) {
            // The files are stored already, so the wait for the compilation is a part of the write: the request is not
            // refused for another project.
            var branch = project.getBranch();
            openedProjectService.write(project, () -> {
                var current = openedProjectService.inTurn(project);
                if (current.isOpened() && Objects.equals(current.getBranch(), branch)) {
                    formatStored(current, uploaded);
                }
                return null;
            });
        }
    }

    private void formatStored(RulesProject project, Collection<String> uploaded) {
        var model = openProject(project).awaitCompiled();
        var folder = getProjectDescriptor(project).getProjectFolder();
        Collection<TableSyntaxNode> compiled;
        if (uploadFormatting.compiledIn(model.getModuleInfo(), folder, uploaded)) {
            compiled = List.of(model.getTableSyntaxNodes());
        } else if (compileWhole(model)) {
            compiled = model.getAllTableSyntaxNodes();
        } else {
            return;
        }
        try {
            // A workbook formatted but not saved is read again, so the session holds what the files hold.
            writing(() -> {
                uploadFormatting.formatOpened(compiled, folder, uploaded);
                return null;
            }, studio -> studio.reset(project.getProjectId()));
        } catch (RuntimeException e) {
            log.warn("The Excel files uploaded into project '{}' stay as uploaded.", project.getBusinessName(), e);
        }
    }

    /**
     * Formats tables and saves each workbook formatted once, without the styles no cell uses any more.
     *
     * @return the identifiers of the tables formatted
     */
    private static List<String> formatAll(List<IOpenLTable> tables) {
        var formatter = new ExcelTableFormatter();
        var formatted = new ArrayList<String>();
        var edited = new ArrayList<IGridTable>();
        var saved = new IdentityHashMap<XlsWorkbookSourceCodeModule, XlsSheetGridModel>();
        try {
            for (var table : tables) {
                var grid = GridTableUtils.getOriginalTable(table.getGridTable());
                grid.edit();
                edited.add(grid);
                if (formatter.format(table, grid)) {
                    var sheet = (XlsSheetGridModel) grid.getGrid();
                    saved.putIfAbsent(sheet.getSheetSource().getWorkbookSource(), sheet);
                    formatted.add(table.getId());
                }
            }
            saved.forEach((workbook, sheet) -> {
                ExcelTableFormatter.removeUnusedStyles((XSSFWorkbook) workbook.getWorkbook());
                TableWriter.saveWorkbook(sheet);
            });
        } finally {
            edited.forEach(IGridTable::stopEditing);
        }
        return formatted;
    }

    /**
     * The project with every module of it compiled.
     *
     * <p>A module set to compile alone leaves the other modules of the project uncompiled, and so does a compilation
     * the reader stopped. The project is compiled whole when it is not, but a compilation the reader stopped is not
     * started again here: the project is refused instead.
     */
    private static ProjectModel compiledWhole(ProjectModel model) {
        if (!compileWhole(model)) {
            throw new ConflictException("table.format.project.stopped.message");
        }
        return model;
    }

    /**
     * Compiles the project whole when it is compiled only in part.
     *
     * @return whether the project is compiled whole: the reader may have stopped the compilation
     */
    private static boolean compileWhole(ProjectModel model) {
        if (!model.isProjectCompilationCompleted()) {
            model.compileProject(true, false);
        }
        return model.isProjectCompilationCompleted();
    }

    /**
     * The project compiled from its workbooks as they are written.
     *
     * <p>The tables are laid out as they were compiled, so a project with a workbook written to since it was compiled
     * ({@link ProjectModel#isWrittenSinceCompiled()}) has its module built from its workbooks again, as Verify builds
     * it.
     */
    private ProjectModel compiledAsWritten(RulesProject project, ProjectModel model) {
        if (!model.isWrittenSinceCompiled()) {
            return model;
        }
        try {
            model.reset(ReloadType.RELOAD);
        } catch (ProjectResolvingException e) {
            throw RuntimeExceptionWrapper.wrap(e);
        }
        return openProject(project).awaitCompiled();
    }

    /**
     * Writes the given properties onto a table of the currently opened project.
     *
     * <p>Only the properties section is rewritten: a property is added, changed or taken away where it stands, and
     * the body of the table is neither read nor sent. A property given no value is removed, and an inherited value
     * applies again in its place.
     *
     * @param project    project owning the table
     * @param tableId    table to write to
     * @param properties the properties to write, each with the text its value is written as
     * @return the table's identifier after the write, which changes when the write changes its {@code id} property
     * @throws ConflictException if the project is held by another user
     */
    @LockForEditing
    public String updateTableProperties(RulesProject project, String tableId,
                                        List<TableProperty> properties,
                                        @Nullable String moduleName,
                                        @Nullable String expectedVersion) {
        var context = getWritableTable(project, tableId, moduleName);
        return renamed(context,
                writing(context, expectedVersion, () -> tablePropertiesService.write(context.table(), properties)));
    }

    /**
     * Delete a table from the currently opened project.
     * <p>
     * The whole table area is cleared from the sheet regardless of the table type. The table no longer exists once the
     * project is recompiled. Its id, and every id it had before, answer that the table is gone.
     *
     * <p>A table of a Markdown module is a file of its own, and the file is deleted. The last table of such a module
     * is refused: a module folder holds at least one file.
     *
     * @throws ConflictException if the project is held by another user
     */
    @LockForEditing
    public void deleteTable(RulesProject project,
                            String tableId,
                            @Nullable String moduleName,
                            @Nullable String expectedVersion) {
        var context = getWritableTable(project, tableId, moduleName);
        Supplier<Void> delete;
        if (MarkdownTables.isMarkdown(context.table())) {
            delete = () -> {
                markdownTableFiles.delete(project, context.module().getModuleInfo(), context.table());
                return null;
            };
        } else {
            var writer = tableWritersFactory.getTableWriter(context.table(), RawTableView.TABLE_TYPE);
            delete = () -> {
                writer.delete();
                return null;
            };
        }
        writing(context, expectedVersion, delete);
        StaleTableIds.deleted(context.module(), context.table().getId());
    }

    /**
     * The id a write of a table answers. The ledger of stale ids learns it when it is not the id the table had: the
     * write renamed the table or changed its {@code id} property.
     */
    private static String renamed(OpenLTableContext context, String written) {
        StaleTableIds.renamed(context.module(), context.table().getId(), written);
        return written;
    }

    /**
     * What a move of a file or a folder of a project renames, to be learned by the ledger of stale ids once the move
     * is done: the tables of the workbooks it moves take ids named after their new place.
     *
     * <p>Only the tables compiled in the session for the project it has open are known; a move of a file of any
     * other project renames nothing the session gave an id to.
     *
     * @param project         the project whose file moves
     * @param sourcePath      the file or the folder that moves, from the project root
     * @param destinationPath where it moves, from the project root
     * @return the action that teaches the ledger the renames
     */
    public Runnable tableRenamesOfMove(RulesProject project, String sourcePath, String destinationPath) {
        var model = getWebStudio().getModel();
        var module = model == null ? null : model.getModuleInfo();
        var folder = module == null ? null : module.getProject().getProjectFolder();
        if (folder == null || !project.isOpened() || !folder.equals(getProjectDescriptor(project).getProjectFolder())) {
            return () -> {
            };
        }
        var renames = new LinkedHashMap<String, String>();
        for (var compiled : model.getCompiledModules()) {
            renames.putAll(TableIds.idsAfterMove(compiled, folder.resolve(sourcePath), folder.resolve(destinationPath)));
        }
        return () -> renames.forEach((from, to) -> StaleTableIds.renamed(folder, from, to));
    }

    /**
     * Creates a table and returns its exact identifier when the destination module already exists.
     *
     * <p>A new module has no compiled table identifier until the project is reopened. Its table is found after the
     * write by name instead.
     *
     * <p>A table is written into a module of the project, or into a new module given by the path of its file. A module
     * name the project does not declare, given without a path, is refused as not found.
     *
     * @return created table identifier, or {@code null} for a newly created module
     */
    @LockForEditing
    public @Nullable String createNewTable(RulesProject project,
                                           CreateNewTableRequest createTableRequest) throws ProjectException {
        if (StringUtils.isNotBlank(createTableRequest.modulePath())) {
            createTableInNewModule(project, createTableRequest);
            return null;
        }
        var moduleName = createTableRequest.moduleName();
        // A module of another name is not made up: a new module is created only from the path of its file.
        var projectModel = openProject(project,
                moduleName,
                () -> new NotFoundException(NO_MODULE_FOR_TABLE, moduleName)).awaitCompiled();
        return writing(() -> tableCreatorService.createTable(createTableRequest, projectModel));
    }

    /**
     * Copy a table into a module of the currently opened project, preserving its formatting.
     *
     * <p>The copy takes the format of its destination: a sheet of a workbook, or a file of its own in a module of
     * Markdown files, in the folder its sheet names, which keeps no formatting. A new module is a workbook for a path
     * of one, and a folder of Markdown files for any other path.
     * <p>
     * The table stays on the server, resolved by its id. It is rebuilt on the destination sheet the way the table
     * editor writes a new table: the body is copied with its styles, merged cells and comments, the header is renamed
     * after the request, and the properties are the requested ones or — when none are given — the source's own. The
     * copy is laid out in one pass, so a copy that keeps the source's name never exists as an indistinguishable
     * duplicate.
     *
     * <p>A copy of a Test, a Run, a Properties or an Environment table may be left without a name, OpenL naming such a
     * table on its own; any other copy needs one. A Properties or an Environment table is copied as it stands.
     *
     * <p>The returned identifier is the copy's own, even when it shares the source's name — a copy kept under the same
     * name is a new version, numbered among the tables sharing that name by where it is written.
     *
     * @param sourceTableId id of the table to copy
     * @param request       the copy request
     * @return the copy's identifier, {@code null} for a newly created module, and the name the copy is shown under
     * @throws ConflictException   if the project is held by another user
     * @throws BadRequestException when the table cannot be copied as the request asks, see
     *                             {@link TableCopyService#requireCopyable}
     */
    @LockForEditing
    public WrittenTable copyTable(RulesProject project,
                                  String sourceTableId,
                                  CopyTableRequest request) throws ProjectException {
        // Resolve the source (with its live grid) before opening the destination module. The resolved POI grid stays
        // valid across the reopen — the copy only reads it — so a copy into another module still sees the source cells.
        var resolved = getOpenLTable(project, sourceTableId);
        var source = resolved.table();
        // A copy of the table the compiler built would be a rule nobody wrote.
        GeneratedTables.refuseAction(resolved.module(), source);
        // Refused before a new module is made for the copy, so nothing is left behind.
        TableCopyService.requireCopyable(source, request);
        // A copy left without a name, such as a Test table, is shown under the name its header gives it.
        var shownName = TableHeaderNames.shownName(source, request.name());
        var sheetName = sheetOfCopy(resolved, request, shownName);
        var modulePath = request.modulePath();
        if (modulePath != null && !modulePath.isBlank()) {
            if (FileTypeHelper.isExcelFile(modulePath)) {
                copyIntoNewModule(project, source, request, sheetName, shownName);
            } else {
                copyIntoNewMarkdownModule(project, source, request, modulePath, shownName);
            }
            return new WrittenTable(null, shownName);
        }
        var projectModel = openProject(project, request.moduleName()).awaitCompiled();
        return new WrittenTable(writing(() -> writeCopy(projectModel, source, request, sheetName, shownName)),
                shownName);
    }

    /**
     * The sheet of a workbook a copy lands on: the one the request names; else, for a copy into the module that holds
     * the source table, the sheet of the source table, as the Copy dialog offers; else a sheet named after the copy.
     * A table of a dependency project is held by no module of this project, so its copy lands on a sheet named after it.
     */
    private static String sheetOfCopy(OpenLTableContext resolved, CopyTableRequest request, String shownName) {
        var requested = request.sheetName();
        if (requested != null && StringUtils.isNotBlank(requested)) {
            return requested;
        }
        var node = resolved.table().getSyntaxNode();
        var sourceSheet = node == null ? null : node.getXlsSheetSourceCodeModule();
        // A table of a dependency project is resolved through a module of this project that does not hold it
        var module = resolved.module().getModuleInfo();
        var intoItsModule = module.containsTable(resolved.table().getUri())
                && request.moduleName().equals(module.getName());
        return intoItsModule && sourceSheet != null ? sourceSheet.getSheetName() : shownName;
    }

    /**
     * A table just written.
     *
     * @param id   the identifier of the table, or {@code null} for a table written into a module of its own, which is
     *             found by its name once the project is read again
     * @param name the name the table is shown under
     */
    public record WrittenTable(@Nullable String id, String name) {
    }

    /**
     * Rebuild the copy on {@code sheetName} of the already-compiled destination module and persist it. A module of
     * Markdown files takes it as a file of its own, in the folder the requested sheet names.
     */
    private String writeCopy(ProjectModel projectModel, IOpenLTable source, CopyTableRequest request,
                             String sheetName, String shownName) {
        var folder = MarkdownTableFiles.folderOf(projectModel.getModuleInfo());
        var compiled = projectModel.compiledModuleOf(projectModel.getXlsModuleNode());
        if (folder == null) {
            return tableCopyService.copyInto(source, request.name(), request.properties(),
                    tableCreatorService.sheetGridModel(projectModel, sheetName), projectModel.getTableSyntaxNodes(),
                    compiled);
        }
        var file = markdownTableFiles.newFile(projectModel, folder, request.sheetName(), shownName,
                OpenLTableUtils.kindOf(source));
        try {
            return tableCopyService.copyInto(source, request.name(), request.properties(), file,
                    projectModel.getTableSyntaxNodes(), compiled);
        } catch (RuntimeException e) {
            // A copy written beside a source that then could not stand down would answer with it: it goes
            try {
                markdownTableFiles.takeBack(projectModel, file);
            } catch (RuntimeException takeBack) {
                e.addSuppressed(takeBack);
            }
            throw e;
        }
    }

    /**
     * Copy a table into a new module of Markdown files: the copy is the first file of the module, in the folder the
     * requested sheet names, and the module is registered once the file is written. The caller resolves the copy by
     * name.
     */
    private void copyIntoNewMarkdownModule(RulesProject project,
                                           IOpenLTable source,
                                           CopyTableRequest request,
                                           String modulePath,
                                           String shownName) {
        var projectDescriptor = getProjectDescriptor(project);
        requireModuleAbsent(projectDescriptor.getModules(), request.moduleName(), modulePath);
        var grid = tableCreatorService.newMarkdownModule(project, projectDescriptor, request.moduleName(),
                modulePath, request.sheetName(), shownName, OpenLTableUtils.kindOf(source));
        writing(() -> tableCopyService.copyInto(source, request.name(), request.properties(), grid,
                new TableSyntaxNode[0], null));
    }

    /**
     * Copy a table into a module that does not exist yet.
     * <p>
     * The module is created empty and registered, then the copy is written into it. The copy's identifier is unknown
     * until the project is recompiled, so the caller finds it after the write by name.
     */
    private void copyIntoNewModule(RulesProject project,
                                   IOpenLTable source,
                                   CopyTableRequest request,
                                   String sheetName,
                                   String shownName) throws ProjectException {
        var moduleCreated = false;
        try {
            var projectDescriptor = getProjectDescriptor(project);
            requireModuleAbsent(projectDescriptor.getModules(), request.moduleName(), request.modulePath());
            tableCreatorService.createEmptyModule(project, projectDescriptor, request.moduleName(),
                    request.modulePath(), sheetName);
            moduleCreated = true;
            // Recompile so the empty module carries a sheet to write into, then rebuild the copy there.
            getWebStudio().reset(project.getProjectId());
            var projectModel = openProject(project, request.moduleName()).awaitCompiled();
            // Through the queue like every other write: the copy is read out of the source table's workbook,
            // which is one this session already holds and another request may be writing.
            writing(() -> writeCopy(projectModel, source, request, sheetName, shownName));
        } catch (RuntimeException | ProjectException e) {
            // The write can fail after the empty module is registered — unlike the atomic create path. Remove
            // the module so no phantom lingers to block a retry; the lock is the interceptor's to give back.
            if (moduleCreated) {
                tableCreatorService.deleteModule(project, request.moduleName(), request.modulePath());
            }
            throw e;
        }
    }

    private void createTableInNewModule(RulesProject project,
                                        CreateNewTableRequest createTableRequest) throws ProjectException {
        if (!(createTableRequest.table() instanceof RawTableView rawTable)) {
            throw new BadRequestException("table.new-module.raw-source.message");
        }
        var projectDescriptor = getProjectDescriptor(project);
        requireModuleAbsent(projectDescriptor.getModules(), createTableRequest.moduleName(),
                createTableRequest.modulePath());
        var newTableName = rawTable.name;
        // Required whether or not the project has a module to compile first: without a name the table is written
        // and then cannot be found again, which answers a successful create with an empty body.
        tableCreatorService.requireTableName(newTableName);
        // The module and its table are written as one, so a refusal leaves nothing behind to clean up. The lock
        // this request took goes back with the refusal, which is the interceptor's to do.
        tableCreatorService.createModuleWithTable(project, projectDescriptor, createTableRequest, rawTable);
    }

    /** Rejects a new module whose name or path already resolves in the project. */
    private static void requireModuleAbsent(List<Module> modules, String moduleName, @Nullable String modulePath) {
        if (modules.stream().map(Module::getName).filter(Objects::nonNull).anyMatch(moduleName::equalsIgnoreCase)) {
            throw new ConflictException("table.new-module.exists.message", moduleName);
        }
        if (declaresPath(modules, modulePath)) {
            throw new ConflictException("table.new-module.exists.message", modulePath);
        }
        var folder = modulePath == null ? null : moduleFolderAround(modules, modulePath);
        if (folder != null) {
            throw new ConflictException("table.new-module.nested.message", modulePath, folder);
        }
    }

    /**
     * Tells whether the project already resolves a module at this path.
     *
     * <p>A declaration in rules.xml is resolved ahead of the wildcards, so one left behind for a file that does not
     * exist yet would name the new module after itself. The table would be created under a name nobody asked for,
     * and the caller that created it could not find it again. A folder is compared without the slash it may end with.
     */
    private static boolean declaresPath(List<Module> modules, @Nullable String modulePath) {
        if (modulePath == null) {
            return false;
        }
        var path = comparedPath(modulePath);
        return modules.stream()
                .map(Module::getRulesRootPath)
                .filter(Objects::nonNull)
                .anyMatch(declared -> comparedPath(declared).equals(path));
    }

    /**
     * Returns the folder of a module of Markdown files that a new module folder would lie in or hold, or {@code null}
     * for none. A module folder reads every Markdown file under it, so a file of the one would be a table of both.
     */
    private static @Nullable String moduleFolderAround(List<Module> modules, String modulePath) {
        if (FileTypeHelper.isExcelFile(modulePath)) {
            return null;
        }
        var path = comparedFolder(modulePath);
        return modules.stream()
                .filter(module -> !module.isModuleWithWildcard())
                .map(Module::getRulesRootPath)
                .filter(Objects::nonNull)
                .filter(declared -> !FileTypeHelper.isExcelFile(declared))
                .filter(declared -> {
                    var folder = comparedFolder(declared);
                    return folder.startsWith(path) || path.startsWith(folder);
                })
                .findFirst()
                .orElse(null);
    }

    /** A module path as two of them are compared: with {@code /}, no slash at its end, in lower case. */
    private static String comparedPath(String path) {
        var normalized = path.replace('\\', '/');
        var end = normalized.length();
        while (end > 0 && normalized.charAt(end - 1) == '/') {
            end--;
        }
        return normalized.substring(0, end).toLowerCase(Locale.ROOT);
    }

    /** A module folder as two of them are compared: its {@link #comparedPath(String) path} and one slash at its end. */
    private static String comparedFolder(String path) {
        return comparedPath(path) + '/';
    }

    private record OpenLTableContext(
            @NotNull
            IOpenLTable table,
            @NotNull
            ProjectModel module
    ) {

        public List<OpenLMessage> getMessages() {
            var tableUri = table.getUri();
            var messages = Stream.of(Severity.values())
                    .flatMap(severity -> module.getMessagesByTsn(tableUri, severity).stream())
                    .toList();
            if (OpenLTableLogic.testedRulesHaveErrors(table, module)) {
                messages = new ArrayList<>(messages);
                messages.add(new OpenLMessage("Tested rules have errors", Severity.WARN));
            }
            return messages;
        }

    }

}
