package org.openl.rules.ruleservice.kafka.publish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.stream.StreamSupport;

import org.apache.kafka.clients.consumer.CommitFailedException;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.slf4j.event.EventConstants;
import org.slf4j.simple.SimpleLogger;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.kafka.RequestMessage;
import org.openl.rules.ruleservice.storelogdata.ObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.StoreLogData;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataException;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataManager;

class KafkaServiceTest {

    private StoreLogDataManager storeLogDataManager;
    private KafkaService kafkaService;
    private KafkaProducer<String, byte[]> dltProducer;
    private KafkaConsumer<String, RequestMessage> consumer;
    private KafkaProducer<String, Object> producer;
    private OpenLService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        storeLogDataManager = mock(StoreLogDataManager.class);
        dltProducer = mock(KafkaProducer.class);
        consumer = mock(KafkaConsumer.class);
        producer = mock(KafkaProducer.class);
        service = mock(OpenLService.class);
        kafkaService = newKafkaService(null);
    }

    private KafkaService newKafkaService(String requestIdHeaderKey) throws KafkaServiceException {
        return newKafkaService(requestIdHeaderKey, "out", "dlt");
    }

    private KafkaService newKafkaService(String requestIdHeaderKey,
                                         String outTopic,
                                         String dltTopic) throws KafkaServiceException {
        return new KafkaService(service,
                requestIdHeaderKey,
                "in",
                outTopic,
                dltTopic,
                consumer,
                producer,
                dltProducer,
                mock(ObjectSerializer.class),
                storeLogDataManager,
                true,
                null);
    }

    private static List<String> headerValues(ProducerRecord<?, ?> producerRecord, String key) {
        return StreamSupport.stream(producerRecord.headers().headers(key).spliterator(), false)
                .map(h -> new String(h.value(), StandardCharsets.UTF_8))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private ProducerRecord<String, Object> sentResult() {
        var sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(producer).send(sent.capture(), any());
        return sent.getValue();
    }

    @SuppressWarnings("unchecked")
    private ProducerRecord<String, byte[]> sentDeadLetter() {
        var sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(dltProducer).send(sent.capture(), any());
        return sent.getValue();
    }

    @Test
    void headersWithoutAValueAreTakenForMissingOnes() throws Exception {
        when(service.getServiceBean()).thenReturn("result");
        var message = new RequestMessage(Object.class.getMethod("toString"),
                new Object[0],
                new byte[0],
                StandardCharsets.UTF_8);
        var consumerRecord = new ConsumerRecord<>("in", 0, 0L, "key", message);
        for (var key : List.of("X-Id", KafkaHeaders.REPLY_TOPIC, KafkaHeaders.REPLY_PARTITION)) {
            consumerRecord.headers().add(key, null);
        }

        newKafkaService("X-Id").processRecord(consumerRecord, ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        var result = sentResult();
        assertEquals("out", result.topic());
        assertNull(result.partition());
        assertEquals("result", result.value());
        assertEquals(36, headerValues(result, "X-Id").getFirst().length());
    }

    @Test
    void messageOfAServiceWithoutAnOutputTopicIsStoredWithoutAReply() throws Exception {
        var message = new RequestMessage(Object.class.getMethod("toString"),
                new Object[0],
                new byte[0],
                StandardCharsets.UTF_8);

        newKafkaService(null, null, null)
                .processRecord(new ConsumerRecord<>("in", 0, 0L, "key", message), ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        verify(storeLogDataManager).store(any());
        verifyNoInteractions(producer, dltProducer);
    }

    @Test
    void failedStoreOfAServiceWithoutADeadLetterTopicIsNotRepeated() throws Exception {
        doThrow(new StoreLogDataException("second entity failed")).when(storeLogDataManager).store(any());
        var message = new RequestMessage(Object.class.getMethod("toString"),
                new Object[0],
                new byte[0],
                StandardCharsets.UTF_8);

        newKafkaService(null, null, null)
                .processRecord(new ConsumerRecord<>("in", 0, 0L, "key", message), ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        verify(storeLogDataManager).store(any());
        verifyNoInteractions(producer, dltProducer);
    }

    @Test
    void failedMessageOfAServiceWithoutADeadLetterTopicIsStoredAsAFault() throws Exception {
        newKafkaService(null, null, null)
                .processRecord(new ConsumerRecord<>("in", 0, 0L, "key", null), ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        verifyNoInteractions(producer, dltProducer);
        var stored = ArgumentCaptor.forClass(StoreLogData.class);
        verify(storeLogDataManager).store(stored.capture());
        assertTrue(stored.getValue().isFault());
    }

    @Test
    void deadLetterRecordHasTheRequestIdOfTheMessageOnce() throws Exception {
        var consumerRecord = consumerRecord("key");
        consumerRecord.headers().add("X-Id", "Yetty".getBytes(StandardCharsets.UTF_8));

        newKafkaService("X-Id").processRecord(consumerRecord, ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        assertEquals(List.of("Yetty"), headerValues(sentDeadLetter(), "X-Id"));
    }

    @Test
    void deadLetterRecordGetsTheRequestIdGeneratedForAMessageWithoutOne() throws Exception {
        var consumerRecord = consumerRecord("key");

        newKafkaService("X-Id").processRecord(consumerRecord, ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        var ids = headerValues(sentDeadLetter(), "X-Id");
        assertEquals(1, ids.size());
        assertEquals(36, ids.getFirst().length());
        // The message read from the input topic is left as it came
        assertNull(consumerRecord.headers().lastHeader("X-Id"));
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

        assertEquals(List.of("key"), headerValues(dltRecord, KafkaHeaders.DLT_ORIGINAL_MESSAGE_KEY));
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

        assertEquals(List.of(IllegalStateException.class.getName()),
                headerValues(dltRecord, KafkaHeaders.DLT_EXCEPTION_FQCN));
    }

    @Test
    void messageWithoutAValueGoesToTheDeadLetterTopic() {
        // Kafka passes no value to the deserializer for a record without a value, such as a tombstone
        var consumerRecord = new ConsumerRecord<String, RequestMessage>("in", 0, 0L, "key", null);

        kafkaService.processRecord(consumerRecord, ZonedDateTime.now(ZoneId.systemDefault()), new CountDownLatch(1));

        var dltRecord = sentDeadLetter();
        assertNull(dltRecord.value());
        var message = dltRecord.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_MESSAGE).value();
        assertEquals("The message has no value.", new String(message, StandardCharsets.UTF_8));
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

    private static ConsumerRecords<String, RequestMessage> records(int partition, long offset) {
        var rawData = "{}".getBytes(StandardCharsets.UTF_8);
        var message = new RequestMessage(null, new IllegalStateException("bad"), rawData, StandardCharsets.UTF_8);
        var topicPartition = new TopicPartition("in", partition);
        return new ConsumerRecords<>(
                Map.of(topicPartition, List.of(new ConsumerRecord<>("in", partition, offset, "key", message))),
                Map.of());
    }

    private List<Map<TopicPartition, OffsetAndMetadata>> recordCommits() {
        var commits = new ArrayList<Map<TopicPartition, OffsetAndMetadata>>();
        doAnswer(invocation -> {
            commits.add(Map.copyOf(invocation.getArgument(0)));
            return null;
        }).when(consumer).commitSync(anyMap());
        return commits;
    }

    private ConsumerRebalanceListener subscribe() {
        kafkaService.subscribeConsumer();
        var listener = ArgumentCaptor.forClass(ConsumerRebalanceListener.class);
        verify(consumer).subscribe(eq(List.of("in")), listener.capture());
        return listener.getValue();
    }

    @Test
    void offsetsOfProcessedRecordsAreCommitted() throws Exception {
        var commits = recordCommits();

        kafkaService.processRecords(records(0, 4));

        assertEquals(List.of(Map.of(new TopicPartition("in", 0), new OffsetAndMetadata(5))), commits);
    }

    @Test
    void offsetsOfRevokedPartitionsAreNotCommittedAgainWhenTheirCommitFails() throws Exception {
        var listener = subscribe();
        kafkaService.processRecords(records(0, 4));
        var revoked = List.of(new TopicPartition("in", 0));
        doThrow(new CommitFailedException()).when(consumer).commitSync(anyMap());
        assertThrows(CommitFailedException.class, () -> listener.onPartitionsRevoked(revoked));
        reset(consumer);
        var commits = recordCommits();

        kafkaService.processRecords(records(1, 7));

        // Committed again, the offset of partition 0 would move back the offset of its new consumer
        assertEquals(List.of(Map.of(new TopicPartition("in", 1), new OffsetAndMetadata(8))), commits);
    }

    @Test
    void offsetsOfLostPartitionsAreDroppedWithoutACommit() throws Exception {
        var listener = subscribe();
        kafkaService.processRecords(records(0, 4));
        clearInvocations(consumer);
        var commits = recordCommits();

        listener.onPartitionsLost(List.of(new TopicPartition("in", 0)));
        kafkaService.processRecords(records(1, 7));

        assertEquals(List.of(Map.of(new TopicPartition("in", 1), new OffsetAndMetadata(8))), commits);
    }

    @Test
    void recordThreadsDoNotKeepTheClassLoaderOfTheServiceThatStartedThem() throws Exception {
        var current = Thread.currentThread();
        var previous = current.getContextClassLoader();
        try (var serviceClassLoader = new URLClassLoader(new URL[0], previous)) {
            current.setContextClassLoader(serviceClassLoader);

            var thread = KafkaService.executor.getThreadFactory().newThread(() -> {
            });

            assertSame(KafkaService.class.getClassLoader(), thread.getContextClassLoader());
            assertTrue(thread.getName().startsWith("kafka-record-"), thread.getName());
        } finally {
            current.setContextClassLoader(previous);
        }
    }

    @Test
    void recordThreadsEndWhenIdle() {
        // Kept once no service runs, they would keep the application in memory after it is stopped
        assertTrue(KafkaService.executor.allowsCoreThreadTimeOut());
    }
}
