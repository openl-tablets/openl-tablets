package org.openl.studio.settings.rest.controller;

import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.openl.rules.webstudio.web.admin.ExperimentalSettings;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.settings.model.SettingsModel;
import org.openl.studio.settings.model.SupportedFeaturesModel;
import org.openl.studio.settings.model.UserManagementMode;
import org.openl.util.StringUtils;

@RestController
@Validated
@RequestMapping(value = "/settings", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Settings")
public class SettingsController {

    private final Environment environment;
    @Qualifier("mailSenderFeature")
    private final BooleanSupplier mailSenderFeature;
    private final TableFormatting tableFormatting;

    @Operation(summary = "msg.get-app-settings.summary", description = "msg.get-app-settings.desc")
    @GetMapping
    public SettingsModel getSettings() {
        var userManagementMode = getUserManagementMode();
        return SettingsModel.builder()
                .userMode(userManagementMode)
                .supportedFeatures(SupportedFeaturesModel.builder()
                        .groupsManagement(userManagementMode == UserManagementMode.EXTERNAL)
                        .userManagement(userManagementMode != null)
                        .emailVerification(mailSenderFeature.getAsBoolean())
                        .personalAccessToken(userManagementMode != null)
                        .auditLog(userManagementMode != null)
                        .markdownTables(
                                environment.getProperty(ExperimentalSettings.MARKDOWN_TABLES, Boolean.class, false))
                        .build())
                .scripts(Stream.of(environment.getProperty("webstudio.javascript.url"))
                        .filter(StringUtils::isNotBlank)
                        .toList())
                .formatTablesOnSave(tableFormatting.onSave())
                .build();
    }

    private UserManagementMode getUserManagementMode() {
        return switch (environment.getProperty("user.mode")) {
            case null -> null;
            case "single" -> null;
            case "multi" -> UserManagementMode.INTERNAL;
            default -> UserManagementMode.EXTERNAL;
        };
    }
}
