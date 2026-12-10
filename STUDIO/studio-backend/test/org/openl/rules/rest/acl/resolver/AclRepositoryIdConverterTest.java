package org.openl.rules.rest.acl.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.repository.api.Repository;
import org.openl.rules.rest.acl.model.AclRepositoryId;
import org.openl.rules.webstudio.security.SecureDesignTimeRepository;
import org.openl.rules.webstudio.web.repository.DeploymentManager;
import org.openl.security.acl.repository.AclRepositoryType;
import org.openl.studio.common.exception.NotFoundException;

/**
 * Reads the repository an access list request names, and refuses a repository that is not configured.
 */
class AclRepositoryIdConverterTest {

    private final SecureDesignTimeRepository designRepositories = mock(SecureDesignTimeRepository.class);
    private final DeploymentManager deploymentManager = mock(DeploymentManager.class);
    private final AclRepositoryIdConverter converter = new AclRepositoryIdConverter(designRepositories,
            deploymentManager);

    @BeforeEach
    void setUp() {
        var design1 = mock(Repository.class);
        when(designRepositories.getRepository("design1")).thenReturn(design1);
        when(deploymentManager.getRepositoryConfigNames()).thenReturn(List.of("production"));
    }

    private static String encoded(AclRepositoryType type, String id) {
        return AclRepositoryId.builder().type(type).id(id).build().encode();
    }

    @Test
    void readsAConfiguredDesignRepository() {
        var id = converter.convert(encoded(AclRepositoryType.DESIGN, "design1"));

        assertEquals(AclRepositoryType.DESIGN, id.getType());
        assertEquals("design1", id.getId());
    }

    @Test
    void readsAConfiguredDeployRepository() {
        var id = converter.convert(encoded(AclRepositoryType.PROD, "production"));

        assertEquals(AclRepositoryType.PROD, id.getType());
        assertEquals("production", id.getId());
    }

    @Test
    void refusesADesignRepositoryThatIsNotConfigured() {
        var source = encoded(AclRepositoryType.DESIGN, "production");

        assertThrows(NotFoundException.class, () -> converter.convert(source));
    }

    @Test
    void refusesADeployRepositoryThatIsNotConfigured() {
        var source = encoded(AclRepositoryType.PROD, "design1");

        assertThrows(NotFoundException.class, () -> converter.convert(source));
    }

    @Test
    void readsAllRepositoriesOfATypeWithoutLookingThemUp() {
        var id = converter.convert(encoded(AclRepositoryType.PROD, null));

        assertEquals(AclRepositoryType.PROD, id.getType());
        assertNull(id.getId());
        verifyNoInteractions(designRepositories);
    }

    @Test
    void refusesAnIdThatIsNotEncoded() {
        assertThrows(IllegalArgumentException.class, () -> converter.convert("design:design1"));
    }
}
