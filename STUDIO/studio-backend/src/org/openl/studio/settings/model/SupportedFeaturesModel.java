package org.openl.studio.settings.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Builder;

@Builder
public record SupportedFeaturesModel(
        @Parameter(description = "If groups management is enabled or not")
        boolean groupsManagement,

        @Parameter(description = "If user management is enabled or not")
        boolean userManagement,

        @Parameter(description = "If email verification is enabled or not")
        boolean emailVerification,

        @Parameter(description = "If personal access tokens are enabled or not")
        boolean personalAccessToken,

        @Parameter(description = "If the audit log is kept or not")
        boolean auditLog,

        @Parameter(description = "If the UI and MCP offer to create tables in Markdown files, an experimental feature")
        boolean markdownTables) {
}
