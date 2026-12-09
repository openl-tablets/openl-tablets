package org.openl.studio.settings.service.repositories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import org.openl.config.InMemoryProperties;
import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.admin.AdministrationSettings;
import org.openl.rules.webstudio.web.admin.RepositoryEditor;
import org.openl.rules.webstudio.web.repository.RepositoryFactoryProxy;
import org.openl.rules.workspace.lw.LocalWorkspaceManager;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.validation.BeanValidationProvider;

/**
 * Deleting the only design repository.
 *
 * @author Yury Molchan
 */
class DesignRepositorySettingsServiceImplTest {

    private final DesignRepositorySettingsServiceImpl service;

    DesignRepositorySettingsServiceImplTest() {
        var environment = new StandardEnvironment();
        environment.getPropertySources().addLast(new MapPropertySource("settings", Map.of(
                AdministrationSettings.DESIGN_REPOSITORY_CONFIGS, "design",
                "repository.design.factory", "repo-jdbc",
                "repository.design.name", "Design",
                "repository.design.uri", "jdbc:h2:mem:design")));
        Props.setEnvironment(environment);
        var proxy = mock(RepositoryFactoryProxy.class);
        when(proxy.getRepoListConfig()).thenReturn(AdministrationSettings.DESIGN_REPOSITORY_CONFIGS);
        service = new DesignRepositorySettingsServiceImpl(
                new RepositoryEditor(proxy, new InMemoryProperties(environment)), new ObjectMapper(),
                mock(BeanValidationProvider.class), mock(LocalWorkspaceManager.class));
    }

    @AfterEach
    void forgetEnvironment() {
        Props.setEnvironment(null);
    }

    @Test
    void refusesToDeleteTheLastRepository() {
        var error = assertThrows(ForbiddenException.class, () -> service.delete("design"));

        assertEquals("openl.error.403.settings.repositories.last.message", error.getErrorCode());
    }

    @Test
    void doesNotFindAnUnknownRepository() {
        assertThrows(NotFoundException.class, () -> service.delete("design9"));
    }
}
