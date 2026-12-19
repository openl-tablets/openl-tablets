package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.storelogdata.annotation.SkipFault;

class SimpleStoreLogDataManagerTest {

    interface Plain {
        void calculate();
    }

    @SkipFault
    interface SkippingFaults {
        void calculate();
    }

    interface SkippingFaultsOfOneMethod {
        @SkipFault
        void calculate();
    }

    private final StoreLogDataService first = mock(StoreLogDataService.class);
    private final StoreLogDataService second = mock(StoreLogDataService.class);
    private final SimpleStoreLogDataManager manager = new SimpleStoreLogDataManager(List.of(first, second));

    @Test
    void isEnabledWithAStorageOnly() {
        assertTrue(manager.isEnabled());
        assertFalse(new SimpleStoreLogDataManager(List.of()).isEnabled());
        assertEquals(List.of(first, second), List.copyOf(manager.getServices()));
        assertThrows(NullPointerException.class, () -> new SimpleStoreLogDataManager(null));
    }

    @Test
    void storesToEveryStorage() throws StoreLogDataException {
        var data = data(Plain.class);

        manager.store(data);

        verify(first).save(data);
        verify(second).save(data);
    }

    @Test
    void storesNothingThatIsIgnored() throws StoreLogDataException {
        var data = data(Plain.class);
        data.ignore();

        manager.store(data);

        verify(first, never()).save(any());
        verify(second, never()).save(any());
    }

    @Test
    void storesNoFaultOfAServiceThatSkipsThem() throws Exception {
        for (var service : List.of(SkippingFaults.class, SkippingFaultsOfOneMethod.class)) {
            var data = data(service);
            data.fault();

            manager.store(data);
        }

        verify(first, never()).save(any());
    }

    @Test
    void storesTheSuccessOfAServiceThatSkipsFaults() throws Exception {
        for (var service : List.of(SkippingFaults.class, SkippingFaultsOfOneMethod.class)) {
            var data = data(service);

            manager.store(data);

            verify(first).save(data);
        }
    }

    @Test
    void passesTheFailureOfAStorage() throws StoreLogDataException {
        var data = data(Plain.class);
        var failure = new StoreLogDataException("database is down");
        doThrow(failure).when(first).save(data);

        assertSame(failure, assertThrows(StoreLogDataException.class, () -> manager.store(data)));
        verify(second, never()).save(data);
    }

    @Test
    void isSynchronousWhenAnyStorageIs() {
        var data = data(Plain.class);
        assertFalse(manager.isAtLeastOneSync(data));

        when(second.isSync(data)).thenReturn(true);

        assertTrue(manager.isAtLeastOneSync(data));
    }

    private static StoreLogData data(Class<?> service) {
        var data = new StoreLogData();
        data.setServiceClass(service);
        try {
            data.setServiceMethod(service.getMethod("calculate"));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
        return data;
    }
}
