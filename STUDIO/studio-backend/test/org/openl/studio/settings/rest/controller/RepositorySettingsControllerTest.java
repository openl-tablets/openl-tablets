package org.openl.studio.settings.rest.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import org.openl.rules.webstudio.web.admin.SettingsService;
import org.openl.studio.settings.service.repositories.DesignRepositorySettingsService;
import org.openl.studio.settings.service.repositories.ProductionRepositorySettingsService;

/**
 * The batch update of the repository settings.
 *
 * @author Yury Molchan
 */
class RepositorySettingsControllerTest {

    private final DesignRepositorySettingsService designService = mock(DesignRepositorySettingsService.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new RepositorySettingsController(designService,
            mock(ProductionRepositorySettingsService.class), settingsService)).build();

    @Test
    void rejectsARepositoryWithoutAType() throws Exception {
        mockMvc.perform(post("/admin/settings/repos/batch").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"design": {"createOrUpdate": [{"name": "Design", "settings": {}}]}}
                        """)).andExpect(status().isBadRequest());

        verify(designService, never()).transform(any());
        verify(settingsService, never()).commit();
    }
}
