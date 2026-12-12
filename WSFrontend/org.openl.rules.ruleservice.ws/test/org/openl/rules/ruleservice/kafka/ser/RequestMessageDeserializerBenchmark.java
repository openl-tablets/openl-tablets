package org.openl.rules.ruleservice.kafka.ser;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;

/**
 * Reads the arguments of a rule from a Kafka message of about 20 KB: a message that is the one argument of the rule
 * and a message that holds two arguments by their names.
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
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class RequestMessageDeserializerBenchmark {

    private final RecordHeaders headers = new RecordHeaders();
    private RequestMessageDeserializer oneArgument;
    private RequestMessageDeserializer twoArguments;
    private byte[] policy;
    private byte[] policyAndState;

    @Setup
    public void setup() throws NoSuchMethodException, RuleServiceInstantiationException, JsonProcessingException {
        var service = mock(OpenLService.class);
        when(service.getServiceBean()).thenReturn(new Object());
        var objectMapper = new ObjectMapper();
        oneArgument = new RequestMessageDeserializer(service, objectMapper, Service.class.getMethod("rate", Policy.class));
        twoArguments = new RequestMessageDeserializer(service,
                objectMapper,
                Service.class.getMethod("rate", Policy.class, String.class));
        var value = new Policy();
        value.number = "P-1";
        value.vehicles = new ArrayList<>();
        for (var i = 0; i < 100; i++) {
            var vehicle = new LinkedHashMap<String, Object>();
            for (var field = 0; field < 10; field++) {
                vehicle.put("field" + field, field % 2 == 0 ? "value " + i : (Object) (i * 1.5));
            }
            value.vehicles.add(vehicle);
        }
        policy = objectMapper.writeValueAsBytes(value);
        policyAndState = objectMapper.writeValueAsString(Map.of("arg0", value, "arg1", "CA"))
                .getBytes(StandardCharsets.UTF_8);
    }

    @Benchmark
    public Object messageOfOneArgument() {
        return oneArgument.deserialize("in", headers, policy);
    }

    @Benchmark
    public Object messageOfTwoArguments() {
        return twoArguments.deserialize("in", headers, policyAndState);
    }

    public interface Service {
        String rate(Policy policy);

        String rate(Policy policy, String state);
    }

    public static class Policy {
        public String number;
        public List<Map<String, Object>> vehicles;
    }
}
