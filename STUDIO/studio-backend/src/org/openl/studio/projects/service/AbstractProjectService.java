package org.openl.studio.projects.service;

import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.acls.domain.BasePermission;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.abstraction.UserWorkspaceProject;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexHealth;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.common.access.Capabilities;
import org.openl.studio.common.utils.AuditFields;
import org.openl.studio.common.utils.DateTimes;
import org.openl.studio.projects.model.FacetCount;
import org.openl.studio.projects.model.ProjectCapabilities;
import org.openl.studio.projects.model.ProjectLockInfo;
import org.openl.studio.projects.model.ProjectRepositoryModel;
import org.openl.studio.projects.model.ProjectStatusSummary;
import org.openl.studio.projects.model.ProjectViewModel;
import org.openl.studio.projects.model.ProjectsPageResponse;
import org.openl.studio.projects.model.TagFacetSummary;
import org.openl.util.StringUtils;

/**
 * Abstract project service.
 *
 * @author Vladyslav Pikus
 */
@NullMarked
@RequiredArgsConstructor
@Slf4j
public abstract class AbstractProjectService<T extends AProject> {

    protected static final Comparator<AProject> PROJECT_BUSINESS_NAME_ORDER =
            Comparator.comparing(AProject::getBusinessName, String.CASE_INSENSITIVE_ORDER);
    private static final Predicate<AProject> ALL_PROJECTS = project -> true;
    private static final ProjectCapabilities EMPTY_CAPABILITIES = ProjectCapabilities.builder()
            .project(Capabilities.builder().build())
            .build();

    protected final RepositoryAclService designRepositoryAclService;
    protected final ProjectAccessService projectAccessService;

    public ProjectsPageResponse getProjects(ProjectCriteriaQuery query, Pageable page) {
        var summaryScope = query.includeSummary()
                ? projectScope(query.withoutFacetFilters(), false)
                : List.<T>of();
        // Without a repository filter the page is a part of the summary scope, so the projects are read once.
        var scope = query.includeSummary() && !query.hasRepositoryFilter()
                ? summaryScope.stream().filter(buildTagsFilterCriteria(query)).toList()
                : projectScope(query, true);

        // getStatus() is uncached, so resolve each project's status at most once and reuse it for both the
        // summary counts and the status sort instead of recomputing it for every sort comparison.
        Map<AProject, ProjectStatus> statuses;
        if (statusesNeeded(query)) {
            statuses = new IdentityHashMap<>();
            resolveStatuses(summaryScope, statuses);
            resolveStatuses(scope, statuses);
        } else {
            statuses = Map.of();
        }

        // Opt-in: only clients that ask for a summary get the counts, so the default list response and its
        // golden files stay unchanged. Counts use the search/dependency/ACL scope but intentionally ignore
        // selected facet values, preserving a stable multi-select rail while the page loads only one slice.
        var statusCounts = query.includeSummary()
                ? ProjectStatusSummary.of(summaryScope.stream()
                        .map(statuses::get)
                        .filter(Objects::nonNull)
                        .collect(Collectors.groupingBy(Function.identity(), Collectors.counting())))
                : null;
        var repositoryCounts = query.includeSummary() ? repositoryCounts(summaryScope, statuses) : null;
        var tagCounts = query.includeSummary() ? tagCounts(summaryScope) : null;

        var filtered = scope.stream()
                .filter(buildStatusFilterCriteria(query, statuses))
                .toList();
        var modifiedAt = modifiedAtNeeded(query) ? resolveModifiedAt(filtered) : Map.<AProject, ZonedDateTime>of();

        var matched = filtered.stream()
                .sorted(comparatorFor(query.sort(), statuses, modifiedAt))
                .toList();

        var pageProjects = matched.stream()
                .skip(page.getOffset())
                .limit(page.getPageSize())
                .toList();

        var content = pageProjects.stream()
                .map(project -> mapProjectResponse(project, query, statuses))
                .map(ProjectViewModel.Builder::build)
                .toList();

        return ProjectsPageResponse.of(
                content,
                page,
                matched.size(),
                statusCounts,
                repositoryCounts,
                tagCounts,
                repositoriesOf(pageProjects, query),
                projectIndexHealth());
    }

    /**
     * The tags that the projects of the query carry, each value with the number of projects that carry it.
     *
     * <p>Only the projects the current user can read are counted, the way the summary of {@link #getProjects}
     * counts them, without building a page of projects.
     *
     * @param query the projects to count; its repository, status and tag filters are ignored
     * @return the tag types, each with its values and their counts
     */
    public List<TagFacetSummary> getTagCounts(ProjectCriteriaQuery query) {
        return tagCounts(projectScope(query.withoutFacetFilters(), false));
    }

    private List<T> projectScope(ProjectCriteriaQuery query, boolean includeTagFilters) {
        var scopeFilter = buildFilterCriteria(query)
                .and(proj -> designRepositoryAclService.isGranted(proj, List.of(BasePermission.READ)));
        if (includeTagFilters) {
            scopeFilter = scopeFilter.and(buildTagsFilterCriteria(query));
        }
        return getProjects0(query)
                .filter(scopeFilter)
                .toList();
    }

    /** The project status used for the summary counts, if this service exposes one. */
    // A hook: the workspace project service overrides it and reads the status of the project.
    @SuppressWarnings("java:S1172")
    protected Optional<ProjectStatus> statusOf(AProject project) {
        return Optional.empty();
    }

    /**
     * Restricts the page content to the requested status, or excludes deleted projects when no status is
     * requested. Applied to the page content only, not to the summary counts.
     */
    protected Predicate<AProject> buildStatusFilterCriteria(ProjectCriteriaQuery query,
                                                            Map<AProject, ProjectStatus> statuses) {
        if (query.includeDeleted()) {
            return ALL_PROJECTS;
        }
        return project -> !project.isDeleted();
    }

    private static boolean statusesNeeded(ProjectCriteriaQuery query) {
        return query.includeSummary() || query.hasStatusFilter() || "status".equals(query.sort());
    }

    private static boolean modifiedAtNeeded(ProjectCriteriaQuery query) {
        return "updated".equals(query.sort());
    }

    private void resolveStatuses(List<? extends AProject> scope, Map<AProject, ProjectStatus> statuses) {
        scope.stream()
                .filter(project -> !statuses.containsKey(project))
                .forEach(project -> statusOf(project).ifPresent(status -> statuses.put(project, status)));
    }

    private Map<AProject, ZonedDateTime> resolveModifiedAt(List<? extends AProject> projects) {
        var modifiedAt = new IdentityHashMap<AProject, ZonedDateTime>();
        projects.forEach(project -> modifiedAt.put(project, modifiedAtOf(project)));
        return modifiedAt;
    }

    private Comparator<AProject> comparatorFor(@Nullable String sort,
                                               Map<AProject, ProjectStatus> statuses,
                                               Map<AProject, ZonedDateTime> modifiedAt) {
        return switch (sort == null ? "" : sort) {
            case "status" -> Comparator.<AProject, String>comparing(p -> statusSortKey(p, statuses),
                    String.CASE_INSENSITIVE_ORDER).thenComparing(PROJECT_BUSINESS_NAME_ORDER);
            case "updated" -> Comparator.<AProject, ZonedDateTime>comparing(modifiedAt::get,
                    Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(PROJECT_BUSINESS_NAME_ORDER);
            default -> PROJECT_BUSINESS_NAME_ORDER;
        };
    }

    private static String statusSortKey(AProject project, Map<AProject, ProjectStatus> statuses) {
        var status = statuses.get(project);
        return status == null ? "" : status.name();
    }

    private static @Nullable ZonedDateTime modifiedAtOf(AProject project) {
        // An unreadable project (getFileData may throw a repository I/O failure) simply has no timestamp.
        return readFileData(project).map(FileData::getModifiedAt).map(DateTimes::atSystemZone).orElse(null);
    }

    protected Predicate<AProject> buildFilterCriteria(ProjectCriteriaQuery query) {
        Predicate<AProject> filter = ALL_PROJECTS;
        if (StringUtils.isNotBlank(query.name())) {
            var nameLower = query.name().toLowerCase(Locale.ROOT);
            filter = filter.and(project -> project.getBusinessName().toLowerCase(Locale.ROOT).contains(nameLower));
        }
        if (StringUtils.isNotBlank(query.author())) {
            var authorLower = query.author().toLowerCase(Locale.ROOT);
            filter = filter.and(project -> authorOf(project).toLowerCase(Locale.ROOT).contains(authorLower));
        }
        if (StringUtils.isNotBlank(query.branch())) {
            var branch = query.branch().trim();
            filter = filter.and(project -> branchNamesOf(project).anyMatch(branch::equals));
        }
        return filter;
    }

    /** Branch names which contain a project. A non-branch-aware service exposes only the current branch. */
    protected Stream<String> branchNamesOf(AProject project) {
        return Stream.of(branchOf(project));
    }

    /**
     * The repositories the projects of a page are stored in, by the repository id each project names. The page
     * tells each repository once instead of every project telling its own.
     */
    // A hook: the workspace project service overrides it and describes the repositories of its projects.
    @SuppressWarnings("java:S1172")
    protected Map<String, ProjectRepositoryModel> repositoriesOf(List<T> projects, ProjectCriteriaQuery query) {
        return Map.of();
    }

    /** Cross-branch index health to include in the project-list response. */
    protected Map<String, IndexHealth> projectIndexHealth() {
        return Map.of();
    }

    /** Last modifier's name, or empty when the project's file data cannot be read. */
    private static String authorOf(AProject project) {
        return readFileData(project).map(FileData::getAuthor).map(UserInfo::getName).orElse("");
    }

    /** Project branch, resolved the same way as the response mapping, or empty when it cannot be read. */
    private static String branchOf(AProject project) {
        return resolveBranch(project, readFileData(project)).orElse("");
    }

    /** Reads a project's file data for the plain-text filter helpers, or empty when it cannot be read. */
    private static Optional<FileData> readFileData(AProject project) {
        try {
            return Optional.ofNullable(project.getFileData());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * The branch shown for a project: the workspace branch for an opened project, otherwise the design
     * branch when the repository supports branches. Kept in one place so branch filtering matches the
     * branch shown in the response.
     */
    private static Optional<String> resolveBranch(AProject project, Optional<FileData> fileData) {
        if (project instanceof UserWorkspaceProject workspaceProject) {
            return Optional.ofNullable(workspaceProject.getBranch());
        }
        return project.getRepository().supports().branches() ? fileData.map(FileData::getBranch) : Optional.empty();
    }

    private Predicate<AProject> buildTagsFilterCriteria(ProjectCriteriaQuery query) {
        if (!query.tagValues().isEmpty()) {
            return project ->
                    project instanceof RulesProject rp
                            && projectHasTags(rp, query.tagValues());
        }
        return ALL_PROJECTS;
    }

    private boolean projectHasTags(RulesProject project, Map<String, Set<String>> tags) {
        var projectTags = tagsOf(project);
        return tags.entrySet().stream().allMatch(tagValues -> {
            var value = projectTags.get(tagValues.getKey());
            return value != null && tagValues.getValue().contains(value);
        });
    }

    private List<FacetCount> repositoryCounts(List<? extends AProject> scope,
                                              Map<AProject, ProjectStatus> statuses) {
        var counts = new HashMap<String, Long>();
        var names = new HashMap<String, String>();
        for (var project : scope) {
            var id = repositoryFacetId(project, statuses);
            counts.merge(id, 1L, Long::sum);
            names.putIfAbsent(id, repositoryFacetName(project, id));
        }
        return counts.entrySet().stream()
                .map(entry -> new FacetCount(entry.getKey(), names.get(entry.getKey()), entry.getValue()))
                .sorted(Comparator.comparing(FacetCount::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(FacetCount::id, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static String repositoryFacetId(AProject project, Map<AProject, ProjectStatus> statuses) {
        if (statuses.get(project) == ProjectStatus.LOCAL) {
            return ProjectCriteriaQuery.LOCAL_REPOSITORY_ID;
        }
        return project.getRepository().getId();
    }

    private static String repositoryFacetName(AProject project, String repositoryId) {
        if (ProjectCriteriaQuery.LOCAL_REPOSITORY_ID.equals(repositoryId)) {
            return "Local";
        }
        return Optional.ofNullable(project.getRepository().getName()).orElse(repositoryId);
    }

    /** Project tags used for the facet counts. Overridden to cache committed tags per revision. */
    protected Map<String, String> tagsOf(RulesProject project) {
        return project.getLocalTags();
    }

    private List<TagFacetSummary> tagCounts(List<? extends AProject> scope) {
        var counts = new TreeMap<String, Map<String, Long>>(String.CASE_INSENSITIVE_ORDER);
        scope.stream()
                .filter(RulesProject.class::isInstance)
                .map(RulesProject.class::cast)
                .map(this::tagsOf)
                .filter(Objects::nonNull)
                .forEach(tags -> tags.forEach((type, value) -> addTagCount(counts, type, value)));
        return counts.entrySet().stream()
                .map(entry -> new TagFacetSummary(entry.getKey(), tagValueCounts(entry.getValue())))
                .toList();
    }

    private static void addTagCount(Map<String, Map<String, Long>> counts, String type, String value) {
        if (StringUtils.isNotBlank(type) && StringUtils.isNotBlank(value)) {
            counts.computeIfAbsent(type, ignored -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER))
                    .merge(value, 1L, Long::sum);
        }
    }

    private static List<FacetCount> tagValueCounts(Map<String, Long> counts) {
        return counts.entrySet().stream()
                .map(entry -> new FacetCount(entry.getKey(), entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * The projects the query is answered from, before any filter.
     *
     * <p>Only the repository filter of the query may change what is returned: a query and its copy
     * {@linkplain ProjectCriteriaQuery#withoutFacetFilters() without the facet filters} get the same projects when
     * neither names a repository.
     */
    protected abstract Stream<T> getProjects0(ProjectCriteriaQuery query);

    // A hook: the workspace project service overrides it and reads the query to include the descriptor.
    @SuppressWarnings("java:S1172")
    protected ProjectViewModel.Builder mapProjectResponse(T src,
                                                          ProjectCriteriaQuery query,
                                                          Map<AProject, ProjectStatus> statuses) {
        return mapProjectResponse(src, statuses);
    }

    protected ProjectViewModel.Builder mapProjectResponse(T src, Map<AProject, ProjectStatus> statuses) {
        var repository = src.getRepository();
        var builder = ProjectViewModel.builder()
                .name(src.getBusinessName())
                .id(src.getProjectId())
                .repository(repository.getId());
        var fileData = fileDataOf(src);
        fileData.ifPresent(metadata -> {
            AuditFields.apply(metadata, builder::modifiedBy, builder::modifiedAt, builder::revision);
            Optional.ofNullable(metadata.getComment()).ifPresent(builder::comment);
        });
        applyLockInfo(src, builder);
        var designRepository = repository;
        if (src instanceof UserWorkspaceProject workspaceProject) {
            designRepository = workspaceProject.getDesignRepository();
            builder.status(workspaceStatus(workspaceProject, statuses));
        }
        resolveBranch(src, fileData).ifPresent(builder::branch);

        if (designRepository != null && designRepository.supports().mappedFolders()) {
            var path = src.getRealPath().replace('\\', '/');
            builder.path(path);
        }

        if (src instanceof RulesProject rulesProject) {
            var tags = tagsOf(rulesProject);
            if (tags != null) {
                tags.forEach(builder::addTag);
            }
        }

        builder.capabilities(computeCapabilities(src));

        return builder;
    }

    private static ProjectStatus workspaceStatus(UserWorkspaceProject project, Map<AProject, ProjectStatus> statuses) {
        var status = statuses.get(project);
        return status == null ? project.getStatus() : status;
    }

    private Optional<FileData> fileDataOf(T project) {
        try {
            return Optional.ofNullable(project.getFileData());
        } catch (RuntimeException e) {
            log.warn("Failed to read metadata for project '{}' in repository '{}'. Omitting audit fields.",
                    safeProjectName(project), safeRepositoryId(project), e);
            return Optional.empty();
        }
    }

    private void applyLockInfo(T project, ProjectViewModel.Builder builder) {
        try {
            if (!project.isOpenedForEditing()) {
                var lockInfo = project.getLockInfo();
                if (lockInfo.isLocked()) {
                    builder.lockInfo(ProjectLockInfo.builder()
                            .lockedBy(lockInfo.getLockedBy())
                            .lockedAt(DateTimes.atSystemZone(lockInfo.getLockedAt()))
                            .build());
                }
            }
        } catch (RuntimeException e) {
            log.warn("Failed to read lock info for project '{}' in repository '{}'. Omitting lock fields.",
                    safeProjectName(project), safeRepositoryId(project), e);
        }
    }

    private ProjectCapabilities computeCapabilities(T project) {
        try {
            return projectAccessService.computeCapabilities(project);
        } catch (RuntimeException e) {
            log.warn("Failed to compute capabilities for project '{}' in repository '{}'. Returning empty capabilities.",
                    safeProjectName(project), safeRepositoryId(project), e);
            return EMPTY_CAPABILITIES;
        }
    }

    private static String safeProjectName(AProject project) {
        try {
            return project.getBusinessName();
        } catch (RuntimeException e) {
            return "<unknown>";
        }
    }

    private static String safeRepositoryId(AProject project) {
        try {
            var repository = project.getRepository();
            return repository == null ? "<none>" : repository.getId();
        } catch (RuntimeException e) {
            return "<unknown>";
        }
    }

}
