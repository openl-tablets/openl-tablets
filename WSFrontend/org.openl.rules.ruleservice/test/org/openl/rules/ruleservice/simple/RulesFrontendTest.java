package org.openl.rules.ruleservice.simple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.ruleservice.core.RuleServiceUndeployException;
import org.openl.rules.ruleservice.management.ServiceManager;

@TestPropertySource(properties = {"production-repository.uri=test-resources/RulesFrontendTest",
        "ruleservice.isProvideRuntimeContext=false",
        "production-repository.factory = repo-file"})
@SpringJUnitConfig(locations = {"classpath:openl-ruleservice-beans.xml"})
class RulesFrontendTest {

    @Autowired
    private RulesFrontend frontend;

    @Autowired
    private ServiceManager serviceManager;

    @Test
    void testGetServices() {
        assertNotNull(serviceManager);
        assertNotNull(frontend);
        Collection<String> services = frontend.getServiceNames();
        assertNotNull(services);
        assertEquals(
                new HashSet<>(
                        Arrays.asList("org.openl.rules.tutorial4.Tutorial4Interface", "simple/name", "RulesFrontendTest_multimodule")),
                new HashSet<>(services));
        assertEquals(3, services.size());
    }

    @Test
    void testProxyServices() throws MethodInvocationException {
        assertEquals("World, Good Morning!", frontend.execute("RulesFrontendTest_multimodule", "worldHello", 10));
        assertThrows(MethodInvocationException.class,
                () -> frontend.execute("RulesFrontendTest_multimodule", "worldHello", (Object) null));

        assertEquals("i: 5 s: World", frontend.execute("RulesFrontendTest_multimodule", "worldHello", 5, "World"));
        assertEquals("i: null s: World", frontend.execute("RulesFrontendTest_multimodule", "worldHello", null, "World"));
        assertEquals("i: 5 s: null", frontend.execute("RulesFrontendTest_multimodule", "worldHello", 5, null));
        assertEquals("i: null s: null", frontend.execute("RulesFrontendTest_multimodule", "worldHello", new Object[]{null, null}));
    }

    @Test
    void serviceCompiledOnItsFirstCallGetsItsOwnRulesDeploy() throws Exception {
        var service = frontend.findServiceByName("simple/name");

        service.getServiceBean();

        var rulesDeploy = service.getServiceContext().getBean("rulesDeploy", RulesDeploy.class);
        assertEquals("simple/name", rulesDeploy.getServiceName());
    }

    @Test
    void testProxyServicesNotExistedMethod() {
        assertThrows(MethodInvocationException.class,
                () -> frontend.execute("RulesFrontendTest_multimodule", "notExistedMethod", 10));
    }

    @Test
    void testProxyServicesNotExistedService() throws RuleServiceUndeployException, MethodInvocationException {
        assertEquals(3, frontend.getServiceNames().size());
        var result = frontend.execute("RulesFrontendTest_multimodule", "worldHello", 10);
        assertEquals("World, Good Morning!", result);
        serviceManager.getServiceByDeploy("RulesFrontendTest/multimodule");

        serviceManager.undeploy("RulesFrontendTest/multimodule");
        assertEquals(Arrays.asList("org.openl.rules.tutorial4.Tutorial4Interface", "simple/name"),
                frontend.getServiceNames());

        var e = assertThrows(MethodInvocationException.class,
                () -> frontend.execute("RulesFrontendTest_multimodule", "notExistedMethod", 10));
        assertTrue(e.getMessage().contains("Service 'RulesFrontendTest_multimodule' is not found."));
    }
}
