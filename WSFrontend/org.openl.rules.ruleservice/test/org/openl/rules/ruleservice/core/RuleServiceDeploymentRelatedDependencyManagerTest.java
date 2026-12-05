package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.ruleservice.management.ServiceManager;
import org.openl.rules.ruleservice.simple.RulesFrontend;

@TestPropertySource(properties = {
        "production-repository.uri=test-resources/RuleServiceDeploymentRelatedDependencyManagerTest",
        "ruleservice.isProvideRuntimeContext=false",
        "production-repository.factory = repo-file"})
@SpringJUnitConfig(locations = {"classpath:openl-ruleservice-beans.xml"})
class RuleServiceDeploymentRelatedDependencyManagerTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void testInstantiation() throws Exception {
        assertNotNull(applicationContext);
        var serviceManager = applicationContext.getBean("serviceManager", ServiceManager.class);
        assertNotNull(serviceManager);
        var frontend = applicationContext.getBean("frontend", RulesFrontend.class);
        assertTrue(print(frontend, "project1", "printJavaBean").contains("project1"));
        assertTrue(print(frontend, "project1", "printJavaBean").contains("javabean"));
        assertEquals("project1javabean1", print(frontend, "project1", "printJavaBean"));
        assertTrue(print(frontend, "project1", "printDatatype").contains("project1"));
        assertTrue(print(frontend, "project1", "printDatatype").contains("datatype"));
        assertEquals("project1datatypefalse", print(frontend, "project1", "printDatatype"));
        assertTrue(print(frontend, "project2", "printJavaBean").contains("project2"));
        assertTrue(print(frontend, "project2", "printJavaBean").contains("javabean"));
        assertEquals("project2javabean1.0", print(frontend, "project2", "printJavaBean"));
        assertTrue(print(frontend, "project2", "printDatatype").contains("project2"));
        assertTrue(print(frontend, "project2", "printDatatype").contains("datatype"));
        assertEquals("project2datatypefalse", print(frontend, "project2", "printDatatype"));
        assertEquals("project2javabean1.0", print(frontend, "multimodule", "printJavaBeanSecond"));
    }

    private static String print(RulesFrontend frontend, String project, String rule) throws Exception {
        return (String) frontend.execute("RuleServiceDeploymentRelatedDependencyManagerTest_" + project, rule);
    }
}
