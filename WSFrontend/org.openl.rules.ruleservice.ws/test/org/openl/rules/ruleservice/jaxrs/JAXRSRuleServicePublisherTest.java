package org.openl.rules.ruleservice.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

import org.openl.rules.ruleservice.core.OpenLService;

/**
 * The address of a REST service.
 *
 * @author Yury Molchan
 */
class JAXRSRuleServicePublisherTest {

    private static String url(String... publishers) {
        var service = mock(OpenLService.class);
        when(service.getUrl()).thenReturn("deployment/project");
        when(service.getPublishers()).thenReturn(Set.of(publishers));
        return new JAXRSRuleServicePublisher(false, List.of(), List.of(), new StandardEnvironment()).getUrl(service);
    }

    @Test
    void kafkaPublisherOfAnyCaseLeavesTheAddressAsIs() {
        assertEquals("deployment/project", url("RESTFUL"));
        assertEquals("deployment/project", url("RESTFUL", "KAFKA"));
        assertEquals("deployment/project", url("RESTFUL", "kafka"));
        assertEquals("REST/deployment/project", url("RESTFUL", "JAVA"));
    }
}
