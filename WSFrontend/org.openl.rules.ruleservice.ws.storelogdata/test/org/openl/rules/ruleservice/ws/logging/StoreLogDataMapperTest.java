package org.openl.rules.ruleservice.ws.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.cxf.interceptor.LoggingMessage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import org.openl.rules.project.model.RulesDeploy.PublisherType;
import org.openl.rules.ruleservice.storelogdata.Converter;
import org.openl.rules.ruleservice.storelogdata.StoreLogData;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataMapper;
import org.openl.rules.ruleservice.storelogdata.annotation.IncomingTime;
import org.openl.rules.ruleservice.storelogdata.annotation.MethodName;
import org.openl.rules.ruleservice.storelogdata.annotation.OutcomingTime;
import org.openl.rules.ruleservice.storelogdata.annotation.Publisher;
import org.openl.rules.ruleservice.storelogdata.annotation.QualifyPublisherType;
import org.openl.rules.ruleservice.storelogdata.annotation.Request;
import org.openl.rules.ruleservice.storelogdata.annotation.Response;
import org.openl.rules.ruleservice.storelogdata.annotation.ServiceName;
import org.openl.rules.ruleservice.storelogdata.annotation.Url;
import org.openl.rules.ruleservice.storelogdata.annotation.Value;

class StoreLogDataMapperTest {

    private static final String SOME_VALUE = RandomStringUtils.insecure().next(10, true, true);

    @Test
    void testPublisherFilteringMapping() {
        var mapper = new StoreLogDataMapper();

        var storeLogData = new StoreLogData();
        final String customString1 = RandomStringUtils.insecure().next(10, true, true);
        final String customString2 = RandomStringUtils.insecure().next(10, true, true);

        Map<String, Object> customValues = storeLogData.getCustomValues();
        customValues.put("customString1", customString1);
        customValues.put("customString2", customString2);

        final var publisher1 = PublisherType.RESTFUL;
        storeLogData.setPublisherType(publisher1);

        var testEntity1 = new TestEntity();
        mapper.map(storeLogData, testEntity1);

        // validation
        assertEquals(customString2, testEntity1.getValue2());
        assertEquals(customString2, testEntity1.getStringValue2());
        assertNull(testEntity1.getValue1());
    }

    @Test
    void testPublisherConvertorMapping() {
        var mapper = new StoreLogDataMapper();

        var storeLogData = new StoreLogData();
        final String customString1 = RandomStringUtils.insecure().next(10, true, true);

        Map<String, Object> customValues = storeLogData.getCustomValues();
        customValues.put("customString1", " " + customString1 + " ");

        final var publisher1 = PublisherType.RESTFUL;
        storeLogData.setPublisherType(publisher1);

        var testEntity = new TestEntity();
        mapper.map(storeLogData, testEntity);

        // validation
        assertEquals(customString1, testEntity.getValue3());
    }

    @Test
    void testSimpleMapping() throws Exception {
        var storeLogData = new StoreLogData();

        final String customString1 = RandomStringUtils.insecure().next(10, true, true);
        final String customString2 = RandomStringUtils.insecure().next(10, true, true);
        final String customString3 = RandomStringUtils.insecure().next(10, true, true);

        Map<String, Object> customValues = storeLogData.getCustomValues();
        customValues.put("customString1", customString1);
        customValues.put("customString2", customString2);
        customValues.put("customString3", customString3);

        final String request = RandomStringUtils.insecure().next(10);
        final String response = RandomStringUtils.insecure().next(10);
        storeLogData.setServiceMethod(StoreLogDataMapperTest.class.getDeclaredMethod("testSimpleMapping"));
        final String url = RandomStringUtils.insecure().next(10);
        final var publisher = PublisherType.RESTFUL;
        final String serviceName = RandomStringUtils.insecure().next(10);

        final ZonedDateTime incomingMessageTime = ZonedDateTime.now(ZoneId.systemDefault());
        final var outcomingMessageTime = ZonedDateTime.now(ZoneId.systemDefault()).plus(1, ChronoUnit.MINUTES);

        storeLogData.setIncomingMessageTime(incomingMessageTime);
        storeLogData.setOutcomingMessageTime(outcomingMessageTime);
        storeLogData.setServiceName(serviceName);
        storeLogData.setPublisherType(publisher);
        var requestLoggingMessage = new LoggingMessage("", "");
        requestLoggingMessage.getPayload().append(request);
        requestLoggingMessage.getAddress().append(url);
        storeLogData.setRequestMessage(requestLoggingMessage);

        var responseLoggingMessage = new LoggingMessage("", "");
        responseLoggingMessage.getPayload().append(response);
        responseLoggingMessage.getAddress().append(url);
        storeLogData.setResponseMessage(responseLoggingMessage);

        var mapper = new StoreLogDataMapper();
        var testEntity = new TestEntity();

        mapper.map(storeLogData, testEntity);

        // validation
        assertEquals(SOME_VALUE, testEntity.getId());
        assertEquals("testSimpleMapping", testEntity.getMethodName());
        assertEquals(incomingMessageTime, testEntity.getIncomingTime());
        assertEquals(outcomingMessageTime, testEntity.getOutcomingTime());
        assertEquals(serviceName, testEntity.getServiceName());
        assertEquals(publisher.toString(), testEntity.getPublisherType());
        assertEquals(url, testEntity.getUrl());
        assertEquals(request, testEntity.getRequest());
        assertEquals(response, testEntity.getResponse());

        // Custom data
        assertEquals(customString1, testEntity.getStringValue1());
        assertEquals(customString2, testEntity.getValue2());
        assertEquals(customString2, testEntity.getStringValue2());
        assertEquals(customString3, testEntity.getStringValue3());
    }

    @Test
    void writesPublicFieldsOverloadedSettersAndPrimitives() {
        var storeLogData = new StoreLogData();
        storeLogData.setPublisherType(PublisherType.RESTFUL);
        storeLogData.setServiceName("service");
        storeLogData.getCustomValues().put("number", 5);
        storeLogData.getCustomValues().put("text", "five");

        var mapper = new StoreLogDataMapper();
        var entity = new WritableEntity();
        mapper.map(storeLogData, entity);
        // the second record of a class takes the same way
        var next = new WritableEntity();
        storeLogData.getCustomValues().put("text", 6);
        mapper.map(storeLogData, next);

        assertEquals("service", entity.serviceName);
        assertEquals(5, entity.getCount());
        assertEquals(-1, entity.getAbsent());
        assertEquals("text:five", entity.overloaded);
        assertEquals("number:6", next.overloaded);
        // a failing setter leaves its value out, the other values are written
        assertNull(entity.failing);
        assertEquals("service", next.serviceName);
    }

    public static class WritableEntity {
        @ServiceName
        public String serviceName;
        @Value("text")
        private Object overloaded;
        @Value("text")
        private String failing;
        private int count;
        private int absent = -1;

        @Value("number")
        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }

        @Value("missing")
        public int getAbsent() {
            return absent;
        }

        public void setAbsent(int absent) {
            this.absent = absent;
        }

        public void setOverloaded(String value) {
            overloaded = "text:" + value;
        }

        public void setOverloaded(Integer value) {
            overloaded = "number:" + value;
        }

        public void setFailing(String value) {
            throw new IllegalStateException("Refused " + value);
        }
    }

    @Test
    void kafkaRecordWithoutValueHasNoRequest() {
        var storeLogData = new StoreLogData();
        storeLogData.setPublisherType(PublisherType.KAFKA);
        storeLogData.setServiceName("service");
        storeLogData.setConsumerRecord(new ConsumerRecord<>("topic", 0, 0L, "key", null));

        var entity = new TestEntity();
        entity.setRequest("unset");
        new StoreLogDataMapper().map(storeLogData, entity);

        assertNull(entity.getRequest());
        assertEquals("service", entity.getServiceName());
        assertEquals("KAFKA", entity.getPublisherType());
    }

    @Test
    void writesThroughTheSetterOfAnAnnotatedBooleanGetter() {
        var storeLogData = new StoreLogData();
        storeLogData.setPublisherType(PublisherType.RESTFUL);
        storeLogData.getCustomValues().put("flag", true);

        var entity = new BooleanEntity();
        new StoreLogDataMapper().map(storeLogData, entity);

        assertTrue(entity.isFlag());
    }

    @Getter
    @Setter
    public static class BooleanEntity {
        @Getter(onMethod_ = {@Value("flag")})
        private boolean flag;
    }

    public static class SomeValueConvertor implements Converter<StoreLogData, String> {
        @Override
        public String apply(StoreLogData value) {
            return SOME_VALUE;
        }
    }

    @Test
    void createsAConverterWithTheLogDataWhenItsConstructorTakesThem() {
        var storeLogData = new StoreLogData();
        storeLogData.setServiceName("service");
        storeLogData.getCustomValues().put("customString1", " value ");

        for (var i = 0; i < 2; i++) {
            // the second record takes the constructors found for the first one
            var entity = new ConvertedEntity();
            new StoreLogDataMapper().map(storeLogData, entity);

            assertEquals("service: value ", entity.getWithLogData());
            assertEquals("value", entity.getWithoutLogData());
            assertEquals("plain: value ", entity.getFailingWithLogData());
        }
    }

    public static class ConvertedEntity {
        @Getter
        @Setter
        @Value(value = "customString1", converter = ServiceNameConvertor.class)
        private String withLogData;
        @Getter
        @Setter
        @Value(value = "customString1", converter = TrimConvertor.class)
        private String withoutLogData;
        @Getter
        @Setter
        @Value(value = "customString1", converter = FailingWithLogDataConvertor.class)
        private String failingWithLogData;
    }

    public static class FailingWithLogDataConvertor implements Converter<String, String> {
        public FailingWithLogDataConvertor() {
            // Used when the constructor with the log data fails
        }

        public FailingWithLogDataConvertor(StoreLogData storeLogData) {
            throw new IllegalStateException("Cannot take " + storeLogData);
        }

        @Override
        public String apply(String value) {
            return "plain:" + value;
        }
    }

    public static class ServiceNameConvertor implements Converter<String, String> {
        private final StoreLogData storeLogData;

        public ServiceNameConvertor(StoreLogData storeLogData) {
            this.storeLogData = storeLogData;
        }

        @Override
        public String apply(String value) {
            return storeLogData.getServiceName() + ":" + value;
        }
    }

    public static class TrimConvertor implements Converter<String, String> {
        @Override
        public String apply(String value) {
            if (value == null) {
                return null;
            }
            return value.trim();
        }
    }

    @NoArgsConstructor
    public static class TestEntity {
        @Getter
        @Setter(onMethod_ = {@Value(converter = SomeValueConvertor.class)})
        private String id;
        @Getter
        @Setter(onMethod_ = {@IncomingTime})
        private ZonedDateTime incomingTime;
        @Getter
        @Setter(onMethod_ = {@OutcomingTime})
        private ZonedDateTime outcomingTime;
        @Getter(onMethod_ = {@Request})
        @Setter
        private String request;
        @Getter
        @Setter(onMethod_ = {@Response})
        private String response;
        @Getter(onMethod_ = {@ServiceName})
        @Setter
        private String serviceName;
        @Getter
        @Setter
        @Url
        private String url;
        @Getter
        @MethodName
        @Setter
        private String methodName;
        @Getter
        @Setter(onMethod_ = {@Publisher})
        private String publisherType;
        @Getter
        @Setter(onMethod_ = {@Value("customString1")})
        private String stringValue1;
        @Getter
        @Setter(onMethod_ = {@Value("customString2")})
        private String stringValue2;
        @Getter
        @Setter(onMethod_ = {@Value("customString3")})
        private String stringValue3;

        @Getter
        @Value("customString1")
        @QualifyPublisherType(org.openl.rules.ruleservice.storelogdata.annotation.PublisherType.KAFKA)
        @Setter
        private String value1;
        @Getter(onMethod_ = {@Value("customString2"), @QualifyPublisherType(org.openl.rules.ruleservice.storelogdata.annotation.PublisherType.RESTFUL)})
        @Setter
        private String value2;
        @Getter
        @Setter
        @Value(value = "customString1", converter = TrimConvertor.class)
        private String value3;

        @Override
        public String toString() {
            return "TestEntity [id=" + id + "]";
        }

    }
}
