package org.openl.studio.projects.model;

import java.time.ZonedDateTime;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Builder;

@Builder
public class ProjectLockInfo {

    @Parameter(description = "Locked by user", required = true)
    public final String lockedBy;

    @Parameter(description = "Locked date and time", required = true)
    public final ZonedDateTime lockedAt;
}
