package org.openl.rules.ruleservice.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import org.openl.rules.ruleservice.loader.DeployClasspathJarsBean;
import org.openl.rules.ruleservice.servlet.ServiceInfo;
import org.openl.rules.ruleservice.servlet.ServiceInfoProvider;

/**
 * The health checks and the service lists of the administration endpoint of OpenL Rule Services.
 */
class AdminRestControllerTest {

    @SuppressWarnings("unchecked")
    private final ObjectProvider<DeployClasspathJarsBean> jars = mock(ObjectProvider.class);
    private final ServiceInfoProvider services = mock(ServiceInfoProvider.class);
    private final AdminRestController controller = new AdminRestController(jars, services, Map.of("title", "Demo"));

    private static ServiceInfo service(String name, boolean failed, Map<String, String> urls) {
        return new ServiceInfo(Instant.EPOCH, name, failed, urls, name, false, "deployment");
    }

    @Test
    void isNotReadyWhileTheJarsOfTheClasspathAreDeployed() {
        var deployer = mock(DeployClasspathJarsBean.class);
        when(jars.getIfAvailable()).thenReturn(deployer);
        when(services.getServicesInfo()).thenReturn(List.of(service("a", false, Map.of())));

        assertEquals(503, controller.readiness().getStatus());

        when(deployer.isDone()).thenReturn(true);
        assertEquals(200, controller.readiness().getStatus());
    }

    @Test
    void isNotReadyWhileTheServicesFoundAtTheStartAreDeployedInTheBackground() {
        when(services.getServicesInfo()).thenReturn(List.of(service("a", false, Map.of())));
        when(services.isStarting()).thenReturn(true);

        assertEquals(503, controller.readiness().getStatus());
        assertEquals(200, controller.startup().getStatus());

        when(services.isStarting()).thenReturn(false);
        assertEquals(200, controller.readiness().getStatus());
    }

    @Test
    void isReadyWithoutServicesOnceTheDeploymentsAreRead() {
        when(services.getServicesInfo()).thenReturn(List.of());

        assertEquals(503, controller.readiness().getStatus());

        when(services.isReady()).thenReturn(true);
        var response = controller.readiness();
        assertEquals(200, response.getStatus());
        assertEquals("EMPTY", response.getEntity());
    }

    @Test
    void isNotReadyWhileAServiceFailed() {
        when(services.getServicesInfo()).thenReturn(List.of(service("a", false, Map.of()),
                service("b", true, Map.of())));

        assertEquals(503, controller.readiness().getStatus());

        when(services.getServicesInfo()).thenReturn(List.of(service("a", false, Map.of())));
        var response = controller.readiness();
        assertEquals(200, response.getStatus());
        assertEquals("READY", response.getEntity());
    }

    @Test
    void listsTheOpenApiDocumentsOfTheRestServicesOnly() {
        when(services.getServicesInfo()).thenReturn(List.of(service("a", false, Map.of("RESTFUL", "/rest/a")),
                service("b", false, Map.of("KAFKA", "topic"))));

        var entity = controller.swaggerUIConfig().getEntity();

        assertEquals(Map.of("urls", List.of(Map.of("name", "a", "url", "/rest/a/openapi.json"))), entity);
    }

    @Test
    void addsTheServicesToTheSettingsOfTheUi() {
        var list = List.of(service("a", false, Map.of()));
        when(services.getServicesInfo()).thenReturn(list);

        assertEquals(Map.of("title", "Demo", "services", list), controller.getServiceInfoWithSettings().getEntity());
    }

    @Test
    void findsNoErrorsOrManifestOfAnUnknownService() {
        when(services.getServiceErrors("known")).thenReturn(List.of());
        // The provider knows no errors of a service it has not got
        when(services.getServiceErrors("unknown")).thenReturn(null);

        assertEquals(200, controller.getServiceErrors("known").getStatus());
        assertEquals(404, controller.getServiceErrors("unknown").getStatus());
        assertEquals(404, controller.getManifest("unknown").getStatus());
    }
}
