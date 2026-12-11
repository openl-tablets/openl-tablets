package org.openl.rules.ruleservice.simple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceRedeployLock;

class RulesFrontendImplTest {

    /** A service whose method tells whether a redeployment could start while the method runs. */
    public static class Service {
        public boolean canRedeploy() throws Exception {
            var writeLock = RuleServiceRedeployLock.getInstance().getWriteLock();
            return CompletableFuture.supplyAsync(() -> {
                if (writeLock.tryLock()) {
                    writeLock.unlock();
                    return true;
                }
                return false;
            }).get();
        }

        public boolean getRedeployable() throws Exception {
            return canRedeploy();
        }
    }

    @Test
    void noServiceIsRedeployedWhileItsMethodRuns() throws Exception {
        var service = mock(OpenLService.class);
        when(service.getName()).thenReturn("service");
        when(service.getServiceBean()).thenReturn(new Service());
        var frontend = new RulesFrontendImpl();
        frontend.registerService(service);

        assertEquals(false, frontend.execute("service", "canRedeploy"));
        assertEquals(false, frontend.getValue("service", "redeployable"));
        assertEquals(true, new Service().canRedeploy());
    }
}
