package org.openl.rules.ruleservice.kafka.publish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.event.EventConstants;
import org.slf4j.simple.SimpleLogger;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.kafka.RequestMessage;
import org.openl.rules.ruleservice.storelogdata.ObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.StoreLogData;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataManager;

class KafkaServiceTest {

    private StoreLogDataManager storeLogDataManager;
    private KafkaService kafkaService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        storeLogDataManager = mock(StoreLogDataManager.class);
        kafkaService = new KafkaService(mock(OpenLService.class),
                null,
                "in",
                "out",
                "dlt",
                mock(KafkaConsumer.class),
                mock(KafkaProducer.class),
                mock(KafkaProducer.class),
                mock(ObjectSerializer.class),
                storeLogDataManager,
                true,
                null);
    }

    private static ConsumerRecord<String, RequestMessage> consumerRecord(String key) {
        var rawData = "{}".getBytes(StandardCharsets.UTF_8);
        var message = new RequestMessage(null, new IllegalStateException("bad"), rawData, StandardCharsets.UTF_8);
        return new ConsumerRecord<>("in", 0, 0L, key, message);
    }

    @Test
    void deadLetterRecordHasOneOriginalKeyHeader() {
        var dltRecord = new ProducerRecord<String, byte[]>("dlt", "key", new byte[0]);

        kafkaService.setDltHeaders(consumerRecord("key"), null, dltRecord);

        var keys = StreamSupport
                .stream(dltRecord.headers().headers(KafkaHeaders.DLT_ORIGINAL_MESSAGE_KEY).spliterator(), false)
                .map(h -> new String(h.value(), StandardCharsets.UTF_8))
                .toList();
        assertEquals(List.of("key"), keys);
    }

    @Test
    void deadLetterRecordOfAnUnreadMessageNamesItsFailureOnce() throws Exception {
        var dltRecord = new ProducerRecord<String, byte[]>("dlt", "key", new byte[0]);
        var consumerRecord = consumerRecord("key");
        // The processing of a message that could not be read fails with the failure of the reading
        Exception failure = null;
        try {
            consumerRecord.value().getParameters();
        } catch (Exception e) {
            failure = e;
        }

        kafkaService.setDltHeaders(consumerRecord, failure, dltRecord);

        var names = StreamSupport
                .stream(dltRecord.headers().headers(KafkaHeaders.DLT_EXCEPTION_FQCN).spliterator(), false)
                .map(h -> new String(h.value(), StandardCharsets.UTF_8))
                .toList();
        assertEquals(List.of(IllegalStateException.class.getName()), names);
    }

    @Test
    void failedDeadLetterSendIsNotStoredWhenErrorsAreNotLogged() throws Exception {
        // The level field of slf4j-simple, the logging of the unit tests: it has no API to change the level
        var level = SimpleLogger.class.getDeclaredField("currentLogLevel");
        level.setAccessible(true);
        var logger = LoggerFactory.getLogger(KafkaService.class);
        var previous = level.getInt(logger);
        level.setInt(logger, EventConstants.ERROR_INT + 10); // SimpleLogger.LOG_LEVEL_OFF
        try {
            var dltRecord = new ProducerRecord<String, byte[]>("dlt", "key", new byte[0]);

            kafkaService.onDltSent(consumerRecord("key"), dltRecord, "dlt", new StoreLogData(), new IOException("x"));

            verify(storeLogDataManager, never()).store(any());
        } finally {
            level.setInt(logger, previous);
        }
    }

    @Test
    void recordThreadsEndWhenIdle() {
        // Kept once no service runs, they would keep the application in memory after it is stopped
        assertTrue(KafkaService.executor.allowsCoreThreadTimeOut());
    }
}
