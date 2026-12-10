package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

import org.openl.rules.common.impl.CommonVersionImpl;

class RuleServiceOpenLServiceInstantiationFactoryImplTest {

    @Test
    void cleansADeploymentNoServiceOfWhichHasBeenCompiled() {
        var factory = new RuleServiceOpenLServiceInstantiationFactoryImpl(null, mock(ApplicationContext.class));
        var description = new ServiceDescription.ServiceDescriptionBuilder().setName("service")
                .setServicePath("deployment/service")
                .setDeployment(new DeploymentDescription("deployment", new CommonVersionImpl("1")))
                .setResourceLoader(mock(ResourceLoader.class))
                .setModules(List.of())
                .build();

        assertDoesNotThrow(() -> factory.clean(description));
    }
}
