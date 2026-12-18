package org.openl.studio.settings.rest.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BooleanSupplier;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import org.openl.rules.webstudio.web.admin.ExperimentalSettings;
import org.openl.studio.projects.service.tables.TableFormatting;
import org.openl.studio.settings.model.SupportedFeaturesModel;

/**
 * Unit tests for {@link SettingsController}.
 *
 * @author Yury Molchan
 */
class SettingsControllerTest {

    private static final BooleanSupplier MAIL_DISABLED = () -> false;

    private static SettingsController controller(MockEnvironment environment) {
        return new SettingsController(environment, MAIL_DISABLED, new TableFormatting(environment));
    }

    private boolean isPersonalAccessTokenEnabled(String userMode) {
        return supportedFeatures(userMode).personalAccessToken();
    }

    private SupportedFeaturesModel supportedFeatures(String userMode) {
        var environment = new MockEnvironment();
        if (userMode != null) {
            environment.setProperty("user.mode", userMode);
        }
        return controller(environment)
                .getSettings()
                .supportedFeatures();
    }

    @Test
    void tellsWhetherTablesAreFormattedOnSave() {
        var environment = new MockEnvironment();
        var controller = controller(environment);

        assertTrue(controller.getSettings().formatTablesOnSave(), "On by default");

        environment.setProperty("table.format-on-save", "false");
        assertFalse(controller.getSettings().formatTablesOnSave(), "Read on every request");
    }

    @Test
    void tellsWhetherNewTablesMayBeWrittenIntoMarkdownFiles() {
        var environment = new MockEnvironment();
        var controller = controller(environment);

        assertFalse(controller.getSettings().supportedFeatures().markdownTables(), "Off by default");

        environment.setProperty(ExperimentalSettings.MARKDOWN_TABLES, "true");
        assertTrue(controller.getSettings().supportedFeatures().markdownTables(), "Read on every request");
    }

    @Test
    void personalAccessTokenEnabledForEveryAuthenticatedMode() {
        assertTrue(isPersonalAccessTokenEnabled("oauth2"));
        assertTrue(isPersonalAccessTokenEnabled("saml"));
        assertTrue(isPersonalAccessTokenEnabled("ad"));
        assertTrue(isPersonalAccessTokenEnabled("multi"));
    }

    @Test
    void personalAccessTokenEnabledForAnyModeOtherThanSingle() {
        // The feature is gated by "user.mode != single", so any non-single mode enables it.
        assertTrue(isPersonalAccessTokenEnabled("some-future-mode"));
    }

    @Test
    void personalAccessTokenDisabledForSingleMode() {
        assertFalse(isPersonalAccessTokenEnabled("single"));
    }

    @Test
    void personalAccessTokenDisabledWhenModeIsNotConfigured() {
        assertFalse(isPersonalAccessTokenEnabled(null));
    }

    @Test
    void settingsKeepTheirNamesOnTheWire() throws JsonProcessingException {
        var environment = new MockEnvironment();
        environment.setProperty("user.mode", "multi");
        environment.setProperty("webstudio.javascript.url", "https://example.com/extra.js");
        var settings = controller(environment)
                .getSettings();

        assertEquals("""
                {"userMode":"INTERNAL","supportedFeatures":{"groupsManagement":false,"userManagement":true,\
                "emailVerification":false,"personalAccessToken":true,"auditLog":true,"markdownTables":false},\
                "scripts":["https://example.com/extra.js"],"formatTablesOnSave":true}""",
                new ObjectMapper().writeValueAsString(settings));
    }

    @Test
    void auditLogKeptInEveryModeButSingle() {
        assertTrue(supportedFeatures("multi").auditLog());
        assertTrue(supportedFeatures("oauth2").auditLog());
        assertFalse(supportedFeatures("single").auditLog());
        assertFalse(supportedFeatures(null).auditLog());
    }
}
