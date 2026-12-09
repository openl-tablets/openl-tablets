package org.openl.rules.ruleservice.kafka.publish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.kafka.RequestMessage;
import org.openl.rules.ruleservice.storelogdata.ObjectSerializer;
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
}
