package org.openl.rules.ruleservice.kafka.publish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
import org.openl.rules.ruleservice.storelogdata.StoreLogDataManager;

class KafkaServiceTest {

    private StoreLogDataManager storeLogDataManager;
    private KafkaService kafkaService;
    private KafkaProducer<String, byte[]> dltProducer;
    private KafkaConsumer<String, RequestMessage> consumer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        storeLogDataManager = mock(StoreLogDataManager.class);
        dltProducer = mock(KafkaProducer.class);
        consumer = mock(KafkaConsumer.class);
        kafkaService = new KafkaService(mock(OpenLService.class),
                null,
                "in",
                "out",
                "dlt",
                consumer,
                mock(KafkaProducer.class),
                dltProducer,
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
    @SuppressWarnings("unchecked")
    void messageWithoutAValueGoesToTheDeadLetterTopic() {
        // Kafka passes no value to the deserializer for a record without a value, such as a tombstone
        var consumerRecord = new ConsumerRecord<String, RequestMessage>("in", 0, 0L, "key", null);

        kafkaService.processRecord(consumerRecord, ZonedDateTime.now(), new CountDownLatch(1));

        var sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(dltProducer).send(sent.capture(), any());
        var dltRecord = (ProducerRecord<String, byte[]>) sent.getValue();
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
    void recordThreadsEndWhenIdle() {
        // Kept once no service runs, they would keep the application in memory after it is stopped
        assertTrue(KafkaService.executor.allowsCoreThreadTimeOut());
    }
}
