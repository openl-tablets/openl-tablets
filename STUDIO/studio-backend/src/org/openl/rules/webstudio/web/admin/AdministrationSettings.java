package org.openl.rules.webstudio.web.admin;


import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonMerge;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;

import org.openl.config.PropertiesHolder;
import org.openl.engine.OpenLSystemProperties;
import org.openl.rules.repository.IgnoredPaths;
import org.openl.studio.settings.converter.SettingPropertyName;
import org.openl.studio.settings.model.constraint.PeriodConstraint;

/**
 * The class contains system settings property names for settings edited in "Administration" page.
 *
 * @author NSamatov
 */
@Setter
public final class AdministrationSettings implements SettingsHolder {

    public static final String USER_WORKSPACE_HOME = "user.workspace.home";
    static final String PROJECT_HISTORY_COUNT = "project.history.count";
    public static final String PROJECT_DETECT_BY_EXCEL_FILES = "project.detect-by-excel-files";
    public static final String UPDATE_SYSTEM_PROPERTIES = "update.system.properties";
    public static final String FORMAT_TABLES_ON_SAVE = "table.format-on-save";
    public static final String DESIGN_REPOSITORY_CONFIGS = "design-repository-configs";
    public static final String PRODUCTION_REPOSITORY_CONFIGS = "production-repository-configs";

    public static final String TEST_RUN_THREAD_COUNT_PROPERTY = "test.run.thread.count";
    public static final String AUTO_COMPILE = "compile.auto";
    public static final String AUDIT_RETENTION = "audit.retention";
    public static final String AUDIT_OUTPUTS_CONSOLE = "audit.outputs.console";

    @Getter
    @Parameter(description = "The maximum count of saved changes for each project per user.")
    @Min(0)
    @SettingPropertyName(PROJECT_HISTORY_COUNT)
    private Integer projectHistoryCount;

    @Getter
    @Parameter(description = "Whether folders without rules.xml can be discovered as projects from Excel files in their root. Enabling this setting slows down the Repository tab.")
    @SettingPropertyName(PROJECT_DETECT_BY_EXCEL_FILES)
    private Boolean detectProjectsByExcelFiles;

    @Getter
    @Parameter(description = """
            The paths no repository shows or changes, such as build files or the files of a version \
            control system: Ant-style patterns relative to the repository root, separated by commas. The .git \
            folder is always ignored.""")
    @SettingPropertyName(IgnoredPaths.PROPERTY)
    private String ignoredPaths;

    @Getter
    @Parameter(description = "Update table properties ('createdOn', 'modifiedBy' etc.) on editing.")
    @SettingPropertyName(UPDATE_SYSTEM_PROPERTIES)
    private Boolean updateSystemProperties;

    @Getter
    @Parameter(description = """
            Format a table with the OpenL table style every time it is saved, created or copied, \
            and every Excel file uploaded into a project. While it is on, a table edit sets no styling but the \
            indent.""")
    @SettingPropertyName(FORMAT_TABLES_ON_SAVE)
    private Boolean formatTablesOnSave;

    @Getter
    @Parameter(description = "Thread number for tests.")
    @Min(1)
    @SettingPropertyName(TEST_RUN_THREAD_COUNT_PROPERTY)
    private Integer testRunThreadCount;

    @Getter
    @Parameter(description = "Turn on/off the Dispatching Validation feature.")
    @SettingPropertyName(OpenLSystemProperties.DISPATCHING_VALIDATION)
    private Boolean dispatchingValidationEnabled;

    @Getter
    @Parameter(description = "Turn on/off verification on edit.")
    @SettingPropertyName(AUTO_COMPILE)
    private Boolean autoCompile;

    @Getter
    @Parameter(description = """
            How long the audit log keeps an event: a number with its unit, such as 90d, 2w, 6m or 1y, or a period \
            in ISO 8601, such as P1Y6M. A number without its unit is refused. Empty keeps the events forever.""")
    @PeriodConstraint
    @SettingPropertyName(AUDIT_RETENTION)
    private String auditRetention;

    @Getter
    @Parameter(description = "Copy every event of the audit log to the server log, by the OpenL.audit logger.")
    @SettingPropertyName(AUDIT_OUTPUTS_CONSOLE)
    private Boolean auditOutputsConsole;

    @Getter
    @Valid
    @NotNull
    @JsonMerge
    private DBSettings db;

    @Getter
    @Valid
    @NotNull
    @JsonMerge
    private ExperimentalSettings experimental;

    public AdministrationSettings() {
        db = new DBSettings();
        experimental = new ExperimentalSettings();
    }

    @Override
    public void load(PropertiesHolder properties) {
        projectHistoryCount = PropertiesHolder.integerOf(properties, PROJECT_HISTORY_COUNT);
        detectProjectsByExcelFiles = Boolean.parseBoolean(properties.getProperty(PROJECT_DETECT_BY_EXCEL_FILES));
        ignoredPaths = properties.getProperty(IgnoredPaths.PROPERTY);
        updateSystemProperties = PropertiesHolder.booleanOf(properties, UPDATE_SYSTEM_PROPERTIES);
        formatTablesOnSave = PropertiesHolder.booleanOf(properties, FORMAT_TABLES_ON_SAVE);
        testRunThreadCount = PropertiesHolder.integerOf(properties, TEST_RUN_THREAD_COUNT_PROPERTY);
        dispatchingValidationEnabled = PropertiesHolder
                .booleanOf(properties, OpenLSystemProperties.DISPATCHING_VALIDATION);
        autoCompile = PropertiesHolder.booleanOf(properties, AUTO_COMPILE);
        auditRetention = properties.getProperty(AUDIT_RETENTION);
        auditOutputsConsole = PropertiesHolder.booleanOf(properties, AUDIT_OUTPUTS_CONSOLE);
        db.load(properties);
        experimental.load(properties);
    }

    @Override
    public void store(PropertiesHolder properties) {
        properties.setProperty(PROJECT_HISTORY_COUNT, projectHistoryCount);
        properties.setProperty(PROJECT_DETECT_BY_EXCEL_FILES, detectProjectsByExcelFiles);
        properties.setProperty(IgnoredPaths.PROPERTY, ignoredPaths);
        properties.setProperty(UPDATE_SYSTEM_PROPERTIES, updateSystemProperties);
        properties.setProperty(FORMAT_TABLES_ON_SAVE, formatTablesOnSave);
        properties.setProperty(TEST_RUN_THREAD_COUNT_PROPERTY, testRunThreadCount);
        properties.setProperty(OpenLSystemProperties.DISPATCHING_VALIDATION, dispatchingValidationEnabled);
        properties.setProperty(AUTO_COMPILE, autoCompile);
        properties.setProperty(AUDIT_RETENTION, auditRetention);
        properties.setProperty(AUDIT_OUTPUTS_CONSOLE, auditOutputsConsole);
        db.store(properties);
        experimental.store(properties);
    }

    @Override
    public void revert(PropertiesHolder properties) {
        properties.revertProperties(USER_WORKSPACE_HOME,
                PROJECT_HISTORY_COUNT,
                PROJECT_DETECT_BY_EXCEL_FILES,
                IgnoredPaths.PROPERTY,
                UPDATE_SYSTEM_PROPERTIES,
                FORMAT_TABLES_ON_SAVE,
                TEST_RUN_THREAD_COUNT_PROPERTY,
                OpenLSystemProperties.DISPATCHING_VALIDATION,
                AUTO_COMPILE,
                AUDIT_RETENTION,
                AUDIT_OUTPUTS_CONSOLE);
        db.revert(properties);
        experimental.revert(properties);
        load(properties);
    }
}
