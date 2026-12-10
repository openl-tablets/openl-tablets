package org.openl.studio.projects.model;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;

import org.openl.rules.repository.api.Pageable;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexHealth;
import org.openl.studio.common.model.PageResponse;

/**
 * A page of projects plus optional list metadata.
 *
 * The summary counts ignore selected project facets and paging, so the client can render the filter rail,
 * workspace counters and total counters without loading every project. The counts are present only when
 * the client requests them via the summary flag.
 */
@Getter
public final class ProjectsPageResponse extends PageResponse<ProjectViewModel> {

    @Parameter(description = "Per-status project counts. Present only when the summary is requested.")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final ProjectStatusSummary statusCounts;

    @Parameter(description = "Per-repository project counts. Present only when the summary is requested.")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final List<FacetCount> repositoryCounts;

    @Parameter(description = "Per-tag-type value counts. Present only when the summary is requested.")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final List<TagFacetSummary> tagCounts;

    @Parameter(description = "Cross-branch project-index health by readable design repository.")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private final Map<String, IndexHealth> projectIndexHealth;

    private ProjectsPageResponse(Collection<ProjectViewModel> content,
                                 Pageable page,
                                 Long total,
                                 ProjectStatusSummary statusCounts,
                                 List<FacetCount> repositoryCounts,
                                 List<TagFacetSummary> tagCounts,
                                 Map<String, IndexHealth> projectIndexHealth) {
        super(content, page, total);
        this.statusCounts = statusCounts;
        this.repositoryCounts = repositoryCounts;
        this.tagCounts = tagCounts;
        this.projectIndexHealth = Map.copyOf(projectIndexHealth);
    }

    public static ProjectsPageResponse of(Collection<ProjectViewModel> content,
                                          Pageable page,
                                          long total,
                                          ProjectStatusSummary statusCounts,
                                          List<FacetCount> repositoryCounts,
                                          List<TagFacetSummary> tagCounts,
                                          Map<String, IndexHealth> projectIndexHealth) {
        return new ProjectsPageResponse(
                content,
                page,
                total,
                statusCounts,
                repositoryCounts,
                tagCounts,
                projectIndexHealth);
    }
}
