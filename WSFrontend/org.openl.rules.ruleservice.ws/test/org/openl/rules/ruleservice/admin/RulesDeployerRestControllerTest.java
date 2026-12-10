package org.openl.rules.ruleservice.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.core.StreamingOutput;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.deployer.RulesDeployerService;
import org.openl.rules.ruleservice.loader.DeploymentsUpdatedEvent;
import org.openl.rules.ruleservice.management.ServiceManager;

/**
 * The answers of the endpoint that deploys, reads and deletes the deployments of OpenL Rule Services.
 */
class RulesDeployerRestControllerTest {

    private final RulesDeployerService deployer = mock(RulesDeployerService.class);
    private final ServiceManager serviceManager = mock(ServiceManager.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final RulesDeployerRestController controller = new RulesDeployerRestController(deployer,
            serviceManager,
            events);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final ServletInputStream body = mock(ServletInputStream.class);

    @BeforeEach
    void setUp() throws IOException {
        when(request.getInputStream()).thenReturn(body);
        var service = mock(OpenLService.class);
        when(service.getDeployPath()).thenReturn("Rules Deployment/project1");
        when(serviceManager.getServicesByDeployment("Rules Deployment")).thenReturn(List.of(service));
    }

    @Test
    void deploysAnArchiveAndTellsTheDeploymentsChanged() throws IOException {
        assertEquals(201, controller.deploy(request).getStatus());
        assertEquals(201, controller.deploy("Rules Deployment", request).getStatus());

        verify(deployer).deploy(body, true);
        verify(deployer).deploy("Rules Deployment", body, true);
        verify(events, times(2)).publishEvent(any(DeploymentsUpdatedEvent.class));
    }

    @Test
    void refusesAnArchiveTheDeployerCannotRead() throws IOException {
        doThrow(new IllegalArgumentException("Not a zip.")).when(deployer).deploy(any(InputStream.class), eq(true));

        var response = controller.deploy(request);

        assertEquals(400, response.getStatus());
        assertEquals("Not a zip.", response.getEntity());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void readsTheArchiveOfADeploymentUnderItsEncodedName() throws IOException {
        var response = controller.read("Rules Deployment");

        assertEquals(200, response.getStatus());
        assertEquals("attachment; filename='Rules%20Deployment.zip'; filename*=UTF-8''Rules%20Deployment.zip",
                response.getHeaderString("Content-Disposition"));
        var output = new ByteArrayOutputStream();
        ((StreamingOutput) response.getEntity()).write(output);
        verify(deployer).read("Rules Deployment", Set.of("Rules Deployment/project1"), output);
    }

    @Test
    void findsNoDeploymentWithoutServices() throws IOException {
        assertEquals(404, controller.read("Other").getStatus());
        assertEquals(404, controller.delete("Other").getStatus());

        verify(deployer, never()).delete(any(), any());
    }

    @Test
    void deletesADeploymentAndTellsTheDeploymentsChanged() throws IOException {
        when(deployer.delete("Rules Deployment", Set.of("Rules Deployment/project1"))).thenReturn(true);

        assertEquals(200, controller.delete("Rules Deployment").getStatus());

        verify(events).publishEvent(any(DeploymentsUpdatedEvent.class));
    }

    @Test
    void findsNoDeploymentTheDeployerCannotDelete() throws IOException {
        assertEquals(404, controller.delete("Rules Deployment").getStatus());

        verify(events, never()).publishEvent(any());
    }
}
