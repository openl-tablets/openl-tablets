package org.openl.rules.webstudio.web.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import org.openl.config.InMemoryProperties;
import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.repository.RepositoryFactoryProxy;

/**
 * The repository settings the editor saves.
 *
 * @author Yury Molchan
 */
class RepositoryEditorTest {

    @AfterEach
    void forgetEnvironment() {
        Props.setEnvironment(null);
    }

    @Test
    void savesARenamedRepositoryWithoutTheSpacesAroundItsName() {
        var environment = new StandardEnvironment();
        environment.getPropertySources().addLast(new MapPropertySource("settings", Map.of(
                AdministrationSettings.DESIGN_REPOSITORY_CONFIGS, "design",
                "repository.design.factory", "repo-jdbc",
                "repository.design.name", "Design",
                "repository.design.uri", "jdbc:h2:mem:design")));
        Props.setEnvironment(environment);
        var properties = new InMemoryProperties(environment);
        var proxy = mock(RepositoryFactoryProxy.class);
        when(proxy.getRepoListConfig()).thenReturn(AdministrationSettings.DESIGN_REPOSITORY_CONFIGS);
        var editor = new RepositoryEditor(proxy, properties);

        editor.getRepositoryConfiguration("design").orElseThrow().setName(" Rules ");
        editor.save();

        assertEquals("Rules", properties.getProperty("repository.design.name"));
    }
}
