package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.interceptors.ServiceInvocationAdviceListener.Instantiator;
import org.openl.rules.ruleservice.storelogdata.advice.StoreLogDataAdvice;
import org.openl.rules.ruleservice.storelogdata.annotation.InjectObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.annotation.PrepareStoreLogData;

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

    @Test
    void anAdviceTakesTheSerializerByItsFieldsAndMethodsOnEveryCall() throws Exception {
        var manager = mock(StoreLogDataManager.class);
        when(manager.isEnabled()).thenReturn(true);
        when(manager.getServices()).thenReturn(List.of());
        var listener = new StoreLogDataServiceInvocationAdviceListener(manager);
        var serializer = mock(ObjectSerializer.class);
        StoreLogDataHolder.get().setObjectSerializer(serializer);
        var method = Service.class.getMethod("rule");
        var advices = new ArrayList<SerializerAdvice>();
        var instantiator = new Instantiator() {
            @Override
            public <T> T instantiate(Class<T> clazz) {
                var advice = new SerializerAdvice();
                advices.add(advice);
                return clazz.cast(advice);
            }
        };

        listener.afterMethodInvocation(method, new Object[0], "first", null, instantiator);
        listener.afterMethodInvocation(method, new Object[0], "second", null, instantiator);

        assertEquals(2, advices.size());
        for (var advice : advices) {
            assertSame(serializer, advice.inherited);
            assertSame(serializer, advice.own);
            assertSame(serializer, advice.bySetter);
            assertNull(advice.notAsked);
        }
        assertEquals("second", StoreLogDataHolder.get().getCustomValues().get("result"));
    }

    @Test
    void anAdviceTakesNothingWhenThereIsNoSerializer() throws Exception {
        var manager = mock(StoreLogDataManager.class);
        when(manager.isEnabled()).thenReturn(true);
        when(manager.getServices()).thenReturn(List.of());
        var listener = new StoreLogDataServiceInvocationAdviceListener(manager);
        var advice = new SerializerAdvice();
        var instantiator = mock(Instantiator.class);
        when(instantiator.instantiate(SerializerAdvice.class)).thenReturn(advice);

        listener.afterMethodInvocation(Service.class.getMethod("rule"), new Object[0], "result", null, instantiator);

        assertNull(advice.inherited);
        assertNull(advice.bySetter);
        assertEquals("result", StoreLogDataHolder.get().getCustomValues().get("result"));
    }

    interface Service {
        @PrepareStoreLogData(SerializerAdvice.class)
        String rule();
    }

    public static class BaseAdvice {
        @InjectObjectSerializer
        public ObjectSerializer inherited;
    }

    public static class SerializerAdvice extends BaseAdvice implements StoreLogDataAdvice {
        @InjectObjectSerializer
        public ObjectSerializer own;
        public ObjectSerializer notAsked;
        ObjectSerializer bySetter;

        @InjectObjectSerializer
        public void setSerializer(ObjectSerializer serializer) {
            this.bySetter = serializer;
        }

        @Override
        public void prepare(Map<String, Object> values, Object[] args, Object result, Exception ex) {
            values.put("result", result);
        }
    }
}
