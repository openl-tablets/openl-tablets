package org.openl.rules.ruleservice.kafka.ser;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.serialization.Deserializer;
import org.jspecify.annotations.Nullable;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceOpenLServiceInstantiationHelper;
import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.kafka.RequestMessage;
import org.openl.rules.ruleservice.kafka.publish.KafkaHelpers;
import org.openl.rules.ruleservice.publish.common.MethodUtils;
import org.openl.types.IOpenMember;

public class RequestMessageDeserializer implements Deserializer<RequestMessage> {

    private final ObjectMapper objectMapper;
    private final OpenLService service;
    /**
     * The methods already found by the headers of a message. The parameters are kept without the spaces around them,
     * so the spelling of the header does not add methods.
     */
    private final Map<MethodKey, Entry> methodMap;
    private final Entry methodParametersWrapperClassInfo;
    private Charset encoding = StandardCharsets.UTF_8;

    public RequestMessageDeserializer(OpenLService service, ObjectMapper objectMapper, Method method)
            throws RuleServiceInstantiationException {
        this.service = Objects.requireNonNull(service, "service cannot be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper cannot be null");
        if (method != null) {
            methodParametersWrapperClassInfo = generateWrapperClass(method);
            methodMap = null;
        } else {
            methodMap = new ConcurrentHashMap<>();
            methodParametersWrapperClassInfo = null;
        }
    }

    public RequestMessageDeserializer(OpenLService service, ObjectMapper objectMapper)
            throws RuleServiceInstantiationException {
        this(service, objectMapper, null);
    }

    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        var encodingValue = configs.get("value.deserializer.encoding");
        if (encodingValue == null) {
            encodingValue = configs.get("deserializer.encoding");
        }
        if (encodingValue instanceof String string) {
            encoding = Charset.forName(string);
        }
    }

    private Entry generateWrapperClass(Method m) throws RuleServiceInstantiationException {
        var serviceBean = service.getServiceBean();
        if (serviceBean == null) {
            throw new RuleServiceInstantiationException(
                    "Service '%s' has failed to initialize.".formatted(service.getName()), service.getException());
        }
        IOpenMember openMember = RuleServiceOpenLServiceInstantiationHelper.getOpenMember(m, serviceBean);
        String[] parameterNames = MethodUtils.getParameterNames(openMember, m, service.isProvideRuntimeContext());
        return new Entry(m, parameterNames);
    }

    @Override
    public RequestMessage deserialize(String topic, byte[] data) {
        return null;
    }

    private String getStringFromHeaders(Headers headers, String key) {
        var header = headers.lastHeader(key);
        if (header != null && header.value() != null) {
            return new String(header.value(), StandardCharsets.UTF_8);
        }
        return null;
    }

    @Override
    public RequestMessage deserialize(String topic, Headers headers, byte[] rawData) {
        if (methodParametersWrapperClassInfo != null) { // This is method type message
            try {
                return buildRequestMessage(methodParametersWrapperClassInfo, rawData);
            } catch (Exception e) {
                return new RequestMessage(methodParametersWrapperClassInfo.method, e, rawData, encoding);
            }
        }
        Method m = null;
        try {
            final var methodName = getStringFromHeaders(headers, KafkaHeaders.METHOD_NAME);
            final var methodParameters = getStringFromHeaders(headers, KafkaHeaders.METHOD_PARAMETERS);
            var key = new MethodKey(methodName,
                    methodParameters == null ? null : List.of(KafkaHelpers.getMethodParameters(methodParameters)));
            var entry = methodMap.get(key);
            if (entry == null) {
                m = KafkaHelpers.findMethodInService(service, methodName, methodParameters);
                entry = generateWrapperClass(m);
                methodMap.put(key, entry);
            } else {
                m = entry.method;
            }
            return buildRequestMessage(entry, rawData);
        } catch (Exception e) {
            return new RequestMessage(m, e, rawData, encoding);
        }
    }

    protected RequestMessage buildRequestMessage(Entry entry, byte[] rawData) throws IOException {
        final var method = entry.method;
        final var numOfParameters = method.getParameterCount();
        return switch (numOfParameters) {
            case 0 -> new RequestMessage(method, new Object[]{}, rawData, encoding);
            case 1 -> {
                Object arg;
                try (var parser = parser(rawData)) {
                    arg = objectMapper.readValue(parser, method.getParameterTypes()[0]);
                }
                yield new RequestMessage(method, new Object[]{arg}, rawData, encoding);
            }
            default -> new RequestMessage(method, readByNames(entry, rawData), rawData, encoding);
        };
    }

    /**
     * Reads the arguments of the method from the fields of a JSON object named as the parameters. A parameter
     * without a field gets {@code null}, a field of no parameter is skipped, and the last of equal fields wins.
     */
    private @Nullable Object[] readByNames(Entry entry, byte[] rawData) throws IOException {
        var types = entry.method.getParameterTypes();
        var parameters = new Object[types.length];
        try (var parser = parser(rawData)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("Expecting a JSON object");
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var index = Arrays.asList(entry.paramNames).indexOf(parser.currentName());
                parser.nextToken();
                if (index < 0) {
                    parser.skipChildren();
                } else {
                    parameters[index] = objectMapper.readValue(parser, types[index]);
                }
            }
        }
        return parameters;
    }

    /**
     * A parser of the message. A message in UTF-8 is read from its bytes; another encoding is decoded to a text
     * first, as the parser itself tells only the Unicode encodings apart.
     */
    private JsonParser parser(byte[] rawData) throws IOException {
        var factory = objectMapper.getFactory();
        return StandardCharsets.UTF_8.equals(encoding) ? factory.createParser(rawData)
                : factory.createParser(new String(rawData, encoding));
    }

    private record MethodKey(@Nullable String name, @Nullable List<String> parameters) {
    }

    private static final class Entry {
        private final Method method;
        private final String[] paramNames;

        private Entry(Method method, String[] paramNames) {
            this.method = Objects.requireNonNull(method);
            this.paramNames = Objects.requireNonNull(paramNames);
        }
    }
}
