package org.openl.rules.ruleservice.storelogdata;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

import org.openl.rules.ruleservice.core.interceptors.ServiceInvocationAdviceListener.Instantiator;
import org.openl.rules.ruleservice.storelogdata.advice.StoreLogDataAdvice;
import org.openl.rules.ruleservice.storelogdata.annotation.InjectObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.annotation.PrepareStoreLogData;

/**
 * Runs what the store of request logs does around a call of a service method: for a method without
 * {@link PrepareStoreLogData}, for one with an advice and for one with an advice that takes the object serializer.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Thread)
@Fork(value = 1)
@Warmup(iterations = 4, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class StoreLogDataAdviceBenchmark {

    private static final Object[] ARGS = {};

    private final StoreLogDataServiceInvocationAdviceListener listener = new StoreLogDataServiceInvocationAdviceListener(
            new NoStores());
    private final Instantiator instantiator = new Instantiator() {
        @Override
        public <T> T instantiate(Class<T> clazz) {
            try {
                return clazz.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    };
    private Method plain;
    private Method advised;
    private Method injected;

    @Setup
    public void setup() throws NoSuchMethodException {
        plain = Service.class.getMethod("plain");
        advised = Service.class.getMethod("advised");
        injected = Service.class.getMethod("injected");
        StoreLogDataHolder.get().setObjectSerializer(new ObjectSerializer() {
            @Override
            public String writeValueAsString(Object obj) {
                return String.valueOf(obj);
            }

            @Override
            public <T> T readValue(String content, Class<T> type) {
                return type.cast(content);
            }
        });
    }

    @TearDown
    public void tearDown() {
        StoreLogDataHolder.remove();
    }

    @Benchmark
    public void methodWithoutAnAdvice() {
        listener.afterMethodInvocation(plain, ARGS, "result", null, instantiator);
    }

    @Benchmark
    public void methodWithAnAdvice() {
        listener.afterMethodInvocation(advised, ARGS, "result", null, instantiator);
    }

    @Benchmark
    public void methodWithAnAdviceTakingTheSerializer() {
        listener.afterMethodInvocation(injected, ARGS, "result", null, instantiator);
    }

    public interface Service {
        String plain();

        @PrepareStoreLogData(PlainAdvice.class)
        String advised();

        @PrepareStoreLogData(SerializerAdvice.class)
        String injected();
    }

    public static class PlainAdvice implements StoreLogDataAdvice {
        @Override
        public void prepare(Map<String, Object> values, Object[] args, Object result, Exception ex) {
            values.put("result", result);
        }
    }

    public static class SerializerAdvice extends PlainAdvice {
        @InjectObjectSerializer
        public ObjectSerializer serializer;
    }

    private static final class NoStores implements StoreLogDataManager {
        @Override
        public boolean isAtLeastOneSync(StoreLogData storeLogData) {
            return false;
        }

        @Override
        public void store(StoreLogData storeLogData) {
            // Nothing is stored
        }

        @Override
        public Collection<StoreLogDataService> getServices() {
            return List.of();
        }

        @Override
        public boolean isEnabled() {
            return true;
        }
    }
}
