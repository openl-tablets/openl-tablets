package org.openl.studio.settings.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;

public final class SupportedFeaturesModel {

    @Parameter(description = "If groups management is enabled or not")
    private final boolean groupsManagement;

    @Parameter(description = "If user management is enabled or not")
    private final boolean userManagement;

    @Parameter(description = "If email verification is enabled or not")
    private final boolean emailVerification;

    @Parameter(description = "If personal access tokens are enabled or not")
    private final boolean personalAccessToken;

    @Parameter(description = "If the audit log is kept or not")
    private final boolean auditLog;

    private SupportedFeaturesModel(Builder builder) {
        this.groupsManagement = builder.groupsManagement;
        this.userManagement = builder.userManagement;
        this.emailVerification = builder.emailVerification;
        this.personalAccessToken = builder.personalAccessToken;
        this.auditLog = builder.auditLog;
    }

    public boolean getGroupsManagement() {
        return groupsManagement;
    }

    public boolean getUserManagement() {
        return userManagement;
    }

    public boolean getEmailVerification() {
        return emailVerification;
    }

    public boolean getPersonalAccessToken() {
        return personalAccessToken;
    }

    public boolean getAuditLog() {
        return auditLog;
    }

    public static Builder builder() {
        return new Builder();
    }

    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    @Setter
    @Accessors(fluent = true)
    public static final class Builder {
        private boolean groupsManagement;
        private boolean userManagement;
        private boolean emailVerification;
        private boolean personalAccessToken;
        private boolean auditLog;

        public SupportedFeaturesModel build() {
            return new SupportedFeaturesModel(this);
        }
    }
}
