package org.openl.rules.ruleservice.kafka.publish;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.UndeclaredThrowableException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.PropertyNamingStrategy;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;

import org.openl.rules.calc.SpreadsheetResultBeanPropertyNamingStrategy;
import org.openl.rules.project.model.RulesDeploy;
import org.openl.rules.project.model.RulesDeploy.PublisherType;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.core.RuleServiceWrapperException;
import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.kafka.RequestMessage;
import org.openl.rules.ruleservice.servlet.RuleServicesFilter;
import org.openl.rules.ruleservice.storelogdata.ObjectSerializer;
import org.openl.rules.ruleservice.storelogdata.StoreLogData;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataException;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataHolder;
import org.openl.rules.ruleservice.storelogdata.StoreLogDataManager;
import org.openl.rules.serialization.ProjectJacksonObjectMapperFactoryBean;

@Slf4j
final class KafkaService implements Runnable {

    private static final AtomicInteger RECORD_THREAD_NUMBER = new AtomicInteger(1);

    /**
     * Calls the services for the records of every topic. Its threads end when no record has come for a while, so they
     * do not keep the application in memory after it is stopped.
     *
     * <p>The queue has no limit, so the executor never runs more threads than its core ones.
     */
    static final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            Runtime.getRuntime().availableProcessors(),
            Runtime.getRuntime().availableProcessors(),
            60L,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            KafkaService::newRecordThread);

    static {
        executor.allowCoreThreadTimeOut(true);
    }

    /**
     * Creates a thread of the record executor. A thread serves the records of every service, so it takes the class
     * loader of the application, not the one of the service whose record started it: that one would stay in memory
     * after the service is undeployed, as long as the thread runs.
     */
    private static Thread newRecordThread(Runnable task) {
        var thread = Thread.ofPlatform()
                .name("kafka-record-", RECORD_THREAD_NUMBER.getAndIncrement())
                .inheritInheritableThreadLocals(false)
                .unstarted(task);
        thread.setContextClassLoader(KafkaService.class.getClassLoader());
        return thread;
    }


    private volatile boolean flag = true;
    private final OpenLService service;
    private final String requestIdHeaderKey;
    private final String inTopic;
    private final @Nullable String outTopic;
    private final @Nullable String dltTopic;
    private final Map<TopicPartition, OffsetAndMetadata> currentOffsets = new HashMap<>();
    private final KafkaProducer<String, Object> producer;
    private final KafkaProducer<String, byte[]> dltProducer;
    private final KafkaConsumer<String, RequestMessage> consumer;
    private Thread loopRunningThread;
    private final ObjectSerializer objectSerializer;
    private final boolean storageEnabled;
    private StoreLogDataManager storeLogDataManager;
    private final SpreadsheetResultBeanPropertyNamingStrategy sprBeanPropertyNamingStrategy;

    // The service owns its topics, its Kafka clients and the log storage it writes to.
    @SuppressWarnings("java:S107")
    KafkaService(OpenLService service,
                 String requestIdHeaderKey,
                 String inTopic,
                 @Nullable String outTopic,
                 @Nullable String dltTopic,
                 KafkaConsumer<String, RequestMessage> consumer,
                 KafkaProducer<String, Object> producer,
                 KafkaProducer<String, byte[]> dltProducer,
                 ObjectSerializer objectSerializer,
                 StoreLogDataManager storeLogDataManager,
                 boolean storageEnabled,
                 RulesDeploy rulesDeploy) throws KafkaServiceException {
        this.service = Objects.requireNonNull(service);
        this.requestIdHeaderKey = requestIdHeaderKey;
        this.inTopic = Objects.requireNonNull(inTopic);
        this.producer = Objects.requireNonNull(producer);
        this.consumer = Objects.requireNonNull(consumer);
        this.dltProducer = Objects.requireNonNull(dltProducer);
        this.objectSerializer = Objects.requireNonNull(objectSerializer);
        if (storageEnabled) {
            this.storeLogDataManager = Objects.requireNonNull(storeLogDataManager);
        }
        this.outTopic = outTopic;
        this.dltTopic = dltTopic;
        this.storageEnabled = storageEnabled;
        try {
            PropertyNamingStrategy propertyNamingStrategy = ProjectJacksonObjectMapperFactoryBean
                    .extractPropertyNamingStrategy(rulesDeploy, service.getClassLoader());
            if (propertyNamingStrategy instanceof SpreadsheetResultBeanPropertyNamingStrategy strategy) {
                this.sprBeanPropertyNamingStrategy = strategy;
            } else {
                this.sprBeanPropertyNamingStrategy = null;
            }
        } catch (RuleServiceInstantiationException e) {
            throw new KafkaServiceException("Failed to initialize 'PropertyNamingStrategy' for kafka service.", e);
        }
    }

    private @Nullable String getOutTopic(ConsumerRecord<?, ?> consumerRecord) {
        var topic = headerValue(consumerRecord, KafkaHeaders.REPLY_TOPIC);
        return topic != null ? topic : outTopic;
    }

    private @Nullable String getDltTopic(ConsumerRecord<?, ?> consumerRecord) {
        var topic = headerValue(consumerRecord, KafkaHeaders.REPLY_DLT_TOPIC);
        if (topic == null) {
            topic = headerValue(consumerRecord, KafkaHeaders.REPLY_TOPIC);
        }
        return topic != null ? topic : dltTopic;
    }

    /**
     * Returns the value of the last header of the given key, or {@code null} when the record has no such header or
     * the header has no value.
     */
    private static @Nullable String headerValue(ConsumerRecord<?, ?> consumerRecord, String key) {
        var header = consumerRecord.headers().lastHeader(key);
        return header == null || header.value() == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }

    /**
     * Subscribes the consumer to the input topic.
     *
     * <p>The offsets of the processed records are committed before their partitions go to another consumer. They are
     * forgotten after that, even when the commit fails, and not committed at all when the partitions are lost: a
     * later commit of them would move back the offsets of the consumer that owns the partitions now.
     */
    void subscribeConsumer() {
        consumer.subscribe(List.of(inTopic), new ConsumerRebalanceListener() {
            @Override
            public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
                if (log.isInfoEnabled()) {
                    log.info("Lost partitions in rebalance. Committing current offsets: {}", currentOffsets);
                }
                try {
                    consumer.commitSync(currentOffsets);
                } finally {
                    currentOffsets.clear();
                }
            }

            @Override
            public void onPartitionsLost(Collection<TopicPartition> partitions) {
                if (log.isInfoEnabled()) {
                    log.info("Lost partitions without a rebalance. Dropping current offsets: {}", currentOffsets);
                }
                currentOffsets.clear();
            }

            @Override
            public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
                // Nothing to do when partitions are assigned.
            }
        });
    }

    private void initialize() {
        loopRunningThread = new Thread(this);
        subscribeConsumer();
    }

    private void runLoop() {
        loopRunningThread.start();
    }

    void start() throws KafkaServiceException {
        try {
            initialize();
            runLoop();
        } catch (Exception e) {
            throw new KafkaServiceException("Failed to start kafka service.", e);
        }
    }

    @Override
    public void run() {
        while (flag) {
            try {
                processRecords(consumer.poll(Duration.ofMillis(100)));
            } catch (Exception e) {
                log.error("Something wrong.", e);
                if (e instanceof InterruptedException) {
                    // The batch was cut short, so the loop ends here rather than polling for the next one
                    // with the interrupt set, which the consumer would refuse anyway.
                    flag = false;
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /**
     * Processes the polled records in parallel, then commits their offsets.
     */
    @SuppressWarnings("FutureReturnValueIgnored")
    void processRecords(ConsumerRecords<String, RequestMessage> records) throws InterruptedException {
        if (records.isEmpty()) {
            return;
        }
        var countDownLatch = new CountDownLatch(records.count());
        var incomingTime = ZonedDateTime.now(ZoneId.systemDefault());
        for (var consumerRecord : records) {
            executor.submit(() -> processRecord(consumerRecord, incomingTime, countDownLatch));
        }
        countDownLatch.await();
        for (var consumerRecord : records) {
            currentOffsets.put(new TopicPartition(consumerRecord.topic(), consumerRecord.partition()),
                    new OffsetAndMetadata(consumerRecord.offset() + 1));
        }
        commitCurrentOffsets();
    }

    void processRecord(ConsumerRecord<String, RequestMessage> consumerRecord,
                               ZonedDateTime incomingTime,
                               CountDownLatch countDownLatch) {
        StoreLogData storeLogData = storageEnabled ? StoreLogDataHolder.get() : null;
        String requestIdHeader = null;
        try {
            if (requestIdHeaderKey != null) {
                requestIdHeader = resolveRequestIdHeader(consumerRecord);
                MDC.put(RuleServicesFilter.REQUEST_ID_KEY, requestIdHeader);
            }
            if (storeLogData != null) {
                storeLogData.setServiceClass(service.getServiceClass());
                storeLogData.setServiceName(service.getName());
                storeLogData.setIncomingMessageTime(incomingTime);
                storeLogData.setPublisherType(PublisherType.KAFKA);
                storeLogData.setObjectSerializer(objectSerializer);
                storeLogData.setConsumerRecord(consumerRecord);
            }
            var requestMessage = consumerRecord.value();
            if (requestMessage == null) {
                // Kafka reads no value, such as that of a tombstone, without the deserializer
                throw new IllegalArgumentException("The message has no value.");
            }
            if (storeLogData != null) {
                storeLogData.setServiceMethod(requestMessage.getMethod());
                storeLogData.setParameters(requestMessage.getParameters());
            }
            var outputTopic = getOutTopic(consumerRecord);
            if (!StringUtils.isBlank(outputTopic)) {
                sendResult(consumerRecord, requestMessage, outputTopic, storeLogData, requestIdHeader);
            } else {
                if (storeLogData != null) {
                    storeLogData.setOutcomingMessageTime(ZonedDateTime.now(ZoneId.systemDefault()));
                    storeLogDataManager.store(storeLogData);
                }
            }
        } catch (InvocationTargetException | UndeclaredThrowableException e) {
            var ex = e.getCause();
            sendError(consumerRecord, storeLogData, ex instanceof Exception e1 ? e1 : e, requestIdHeader);
        } catch (Exception e) {
            sendError(consumerRecord, storeLogData, e, requestIdHeader);
        } finally {
            countDownLatch.countDown();
            if (storageEnabled) {
                StoreLogDataHolder.remove();
            }
            if (requestIdHeader != null) {
                MDC.remove(RuleServicesFilter.REQUEST_ID_KEY);
            }
        }
    }

    /**
     * Returns the request id from the message header, or a new random id when the header is blank.
     */
    private String resolveRequestIdHeader(ConsumerRecord<String, RequestMessage> consumerRecord) {
        var requestIdHeader = headerValue(consumerRecord, requestIdHeaderKey);
        return StringUtils.isBlank(requestIdHeader) ? UUID.randomUUID().toString() : requestIdHeader;
    }

    /**
     * Invokes the requested service method and sends its result to the output topic.
     */
    @SuppressWarnings("FutureReturnValueIgnored")
    private void sendResult(ConsumerRecord<String, RequestMessage> consumerRecord,
                            RequestMessage requestMessage,
                            String outputTopic,
                            @Nullable StoreLogData storeLogData,
                            @Nullable String requestIdHeader) throws Exception {
        var result = requestMessage.getMethod()
                .invoke(service.getServiceBean(), requestMessage.getParameters());
        var producerRecord = new ProducerRecord<>(outputTopic,
                partition(consumerRecord, KafkaHeaders.REPLY_PARTITION),
                consumerRecord.key(),
                result);
        if (requestIdHeader != null) {
            producerRecord.headers().add(requestIdHeaderKey, requestIdHeader.getBytes(StandardCharsets.UTF_8));
        }
        forwardHeadersToOutput(consumerRecord, producerRecord);

        if (storeLogData != null) {
            storeLogData.setOutcomingMessageTime(ZonedDateTime.now(ZoneId.systemDefault()));
        }
        producer.send(producerRecord,
                (metadata, exception) -> onResultSent(consumerRecord,
                        requestMessage,
                        producerRecord,
                        storeLogData,
                        requestIdHeader,
                        exception));
    }

    /**
     * Stores the log data of a sent result, or sends the request to the dead letter queue when sending or storing
     * fails.
     */
    private void onResultSent(ConsumerRecord<String, RequestMessage> consumerRecord,
                              RequestMessage requestMessage,
                              ProducerRecord<String, Object> producerRecord,
                              @Nullable StoreLogData storeLogData,
                              @Nullable String requestIdHeader,
                              @Nullable Exception exception) {
        if (storeLogData != null) {
            storeLogData.setProducerRecord(producerRecord);
        }
        var failure = exception;
        if (exception == null && storeLogData != null) {
            try {
                storeLogDataManager.store(storeLogData);
            } catch (StoreLogDataException e) {
                failure = e;
            }
        }
        if (failure != null) {
            try {
                if (log.isErrorEnabled()) {
                    log.error(
                            "Failed to send a result message for method '{}' in service '{}' to output topic '{}'.",
                            requestMessage.getMethod(),
                            service.getDeployPath(),
                            getOutTopic(consumerRecord), failure);
                }
            } catch (Exception e) {
                log.error("Unexpected error.", e);
            }
            sendErrorToDlt(consumerRecord, failure, storeLogData, requestIdHeader);
        }
    }

    private void commitCurrentOffsets() {
        try {
            consumer.commitSync(currentOffsets);
            if (log.isDebugEnabled()) {
                log.debug("Current offsets have been committed: {}", currentOffsets);
            }
        } catch (Exception e) {
            if (log.isErrorEnabled()) {
                log.error("Failed to commit current offsets: {}", currentOffsets, e);
            }
        }
    }

    private void sendError(ConsumerRecord<String, RequestMessage> consumerRecord, StoreLogData storeLogData, Exception e, String requestIdHeader) {
        if (log.isErrorEnabled()) {
            log.error("Failed to process a message from input topic '{}'.", inTopic, e);
        }
        sendErrorToDlt(consumerRecord, e, storeLogData, requestIdHeader);
    }

    private void forwardHeadersToDlt(ConsumerRecord<?, ?> originalRecord, ProducerRecord<?, ?> dltRecord) {
        for (Header header : originalRecord.headers()) {
            dltRecord.headers().add(header);
        }
    }

    private void forwardHeadersToOutput(ConsumerRecord<?, ?> originalRecord, ProducerRecord<?, ?> outputRecord) {
        for (Header header : originalRecord.headers().headers(KafkaHeaders.CORRELATION_ID)) {
            outputRecord.headers().add(header);
        }
    }

    void setDltHeaders(ConsumerRecord<String, RequestMessage> consumerRecord,
                       @Nullable Exception e,
                       ProducerRecord<?, ?> dltRecord) {
        dltRecord.headers()
                .add(KafkaHeaders.DLT_ORIGINAL_MESSAGE_KEY,
                        consumerRecord.key() == null ? null : consumerRecord.key().getBytes(StandardCharsets.UTF_8));
        dltRecord.headers()
                .add(KafkaHeaders.DLT_ORIGINAL_PARTITION,
                        String.valueOf(consumerRecord.partition()).getBytes(StandardCharsets.UTF_8));
        dltRecord.headers()
                .add(KafkaHeaders.DLT_ORIGINAL_OFFSET,
                        String.valueOf(consumerRecord.offset()).getBytes(StandardCharsets.UTF_8));
        dltRecord.headers()
                .add(KafkaHeaders.DLT_ORIGINAL_TOPIC, consumerRecord.topic().getBytes(StandardCharsets.UTF_8));

        var readFailure = consumerRecord.value() == null ? null : consumerRecord.value().getException();
        setDltHeadersForException(dltRecord, readFailure);
        // A message that could not be read fails the processing with the same exception
        if (e != readFailure) {
            setDltHeadersForException(dltRecord, e);
        }
    }

    private void setDltHeadersForException(ProducerRecord<?, ?> dltRecord, Exception exception) {
        if (exception != null) {
            dltRecord.headers()
                    .add(KafkaHeaders.DLT_EXCEPTION_FQCN, exception.getClass().getName().getBytes(StandardCharsets.UTF_8));
            dltRecord.headers()
                    .add(KafkaHeaders.DLT_EXCEPTION_MESSAGE,
                            Optional.ofNullable(RuleServiceWrapperException.create(exception, sprBeanPropertyNamingStrategy).getMessage())
                                    .map(s -> s.getBytes(StandardCharsets.UTF_8))
                                    .orElse(null));
            dltRecord.headers()
                    .add(KafkaHeaders.DLT_EXCEPTION_STACKTRACE,
                            ExceptionUtils.getStackTrace(exception).getBytes(StandardCharsets.UTF_8));
        }
    }

    @SuppressWarnings("FutureReturnValueIgnored")
    private void sendErrorToDlt(ConsumerRecord<String, RequestMessage> consumerRecord,
                                Exception e,
                                StoreLogData storeLogData,
                                String requestIdHeader) {
        final var recordDltTopic = getDltTopic(consumerRecord);
        if (StringUtils.isEmpty(recordDltTopic)) {
            // Nothing to send it to, so the failure is only stored. A failure of the store itself is not stored
            // again: a part of the data may be stored already.
            if (storeLogData != null && !(e instanceof StoreLogDataException)) {
                storeLogData.setOutcomingMessageTime(ZonedDateTime.now(ZoneId.systemDefault()));
                storeLogData.fault();
                store(storeLogData);
            }
            return;
        }
        try {
            var dltRecord = new ProducerRecord<>(recordDltTopic,
                    partition(consumerRecord, KafkaHeaders.REPLY_DLT_PARTITION),
                    consumerRecord.key(),
                    rawData(consumerRecord));
            forwardHeadersToDlt(consumerRecord, dltRecord);
            // The forwarded headers carry the id of the message, so only an id generated for it is added
            if (requestIdHeader != null && !requestIdHeader.equals(headerValue(consumerRecord, requestIdHeaderKey))) {
                dltRecord.headers().add(requestIdHeaderKey, requestIdHeader.getBytes(StandardCharsets.UTF_8));
            }
            setDltHeaders(consumerRecord, e, dltRecord);
            if (storeLogData != null) {
                storeLogData.setOutcomingMessageTime(ZonedDateTime.now(ZoneId.systemDefault()));
            }
            dltProducer.send(dltRecord,
                    (metadata, exception) -> onDltSent(consumerRecord,
                            dltRecord,
                            recordDltTopic,
                            storeLogData,
                            exception));
        } catch (Exception e1) {
            if (log.isErrorEnabled()) {
                log.error("Failed to send a message to dead letter queue topic '{}'.{}Payload: {}",
                        recordDltTopic,
                        System.lineSeparator(),
                        payload(consumerRecord), e1);
            }
        }
    }

    /**
     * Returns the partition the given header names, or {@code null} to let the producer choose it.
     */
    private static @Nullable Integer partition(ConsumerRecord<?, ?> consumerRecord, String key) {
        var partition = headerValue(consumerRecord, key);
        return partition == null ? null : Integer.valueOf(partition);
    }

    private static byte @Nullable [] rawData(ConsumerRecord<String, RequestMessage> consumerRecord) {
        return consumerRecord.value() == null ? null : consumerRecord.value().getRawData();
    }

    private static @Nullable String payload(ConsumerRecord<String, RequestMessage> consumerRecord) {
        return consumerRecord.value() == null ? null : consumerRecord.value().asText();
    }

    void onDltSent(ConsumerRecord<String, RequestMessage> consumerRecord,
                   ProducerRecord<String, byte[]> dltRecord,
                   String recordDltTopic,
                   @Nullable StoreLogData storeLogData,
                   @Nullable Exception exception) {
        if (storeLogData != null) {
            storeLogData.setDltRecord(dltRecord);
            storeLogData.fault();
        }
        if (exception != null) {
            log.error("Failed to send a message to dead letter queue topic '{}'.{}Payload: {}",
                    recordDltTopic,
                    System.lineSeparator(),
                    payload(consumerRecord), exception);
        } else if (storeLogData != null) {
            store(storeLogData);
        }
    }

    private void store(StoreLogData storeLogData) {
        try {
            storeLogDataManager.store(storeLogData);
        } catch (StoreLogDataException e) {
            log.error("Failed on data store operation.", e);
        }
    }

    void stop() throws InterruptedException {
        flag = false;
        loopRunningThread.join();
    }
}
