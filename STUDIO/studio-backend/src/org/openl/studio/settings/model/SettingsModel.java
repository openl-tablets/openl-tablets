package org.openl.studio.settings.model;

import java.util.List;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Builder;

@Builder
public record SettingsModel(
        @Parameter(description = "User management mode")
        UserManagementMode userMode,

        @Parameter(required = true)
        SupportedFeaturesModel supportedFeatures,

        @Parameter(description = "List of JavaScript files to be loaded in the application")
        List<String> scripts,

        @Parameter(description = """
                Whether a table is formatted with the OpenL table style every time it is saved. While it is, a table \
                edit sets no styling but the indent.""")
        boolean formatTablesOnSave) {

    public SettingsModel {
        scripts = scripts == null ? List.of() : List.copyOf(scripts);
    }
}
