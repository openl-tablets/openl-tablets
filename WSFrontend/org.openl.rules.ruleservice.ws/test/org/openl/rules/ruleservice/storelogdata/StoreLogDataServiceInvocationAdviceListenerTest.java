package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.interceptors.ServiceInvocationAdviceListener.Instantiator;

class StoreLogDataServiceInvocationAdviceListenerTest {

    @AfterEach
    void tearDown() {
        StoreLogDataHolder.remove();
    }

    @Test
    void callOfAMethodWithoutAdvicesLeavesNoRecordOnTheThread() throws Exception {
        var manager = mock(StoreLogDataManager.class);
        when(manager.isEnabled()).thenReturn(true);
        when(manager.getServices()).thenReturn(List.of());
        var listener = new StoreLogDataServiceInvocationAdviceListener(manager);
        var method = Object.class.getMethod("toString");
        var args = new Object[0];
        var instantiator = mock(Instantiator.class);

        listener.beforeMethodInvocation(method, args, null, null, instantiator);
        listener.afterMethodInvocation(method, args, "result", null, instantiator);

        assertNull(StoreLogDataHolder.RULESERVICE_LOGGING_HOLDER.get());
    }
}
