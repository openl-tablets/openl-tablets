package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.interceptor.LoggingMessage;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CollectResponseMessageOutInterceptorTest {

    private static final String BODY = "{\"result\":42}";

    private final ByteArrayOutputStream client = new ByteArrayOutputStream();

    @AfterEach
    void cleanUp() {
        StoreLogDataHolder.remove();
    }

    @Test
    void holdsTheResponseBackUntilSynchronousLoggingIsStored() throws Exception {
        var manager = new Manager(true);
        var message = message("application/json");
        manager.onStore = () -> assertEquals(0, client.size(), "nothing reaches the client before it is stored");

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        write(message, BODY);

        assertEquals(BODY, client.toString(StandardCharsets.UTF_8));
        assertEquals(1, manager.stored.size());
        assertTrue(payload(manager).contains(BODY), payload(manager));
        assertSame(client, message.getContent(OutputStream.class), "the stream of the client is put back");
    }

    @Test
    void sendsALargeResponseKeptInATemporaryFileOnceItIsStored() throws Exception {
        var manager = new Manager(true);
        var message = message("application/json");
        manager.onStore = () -> assertEquals(0, client.size(), "nothing reaches the client before it is stored");
        // Larger than the part of the body kept in memory, so the rest goes to a temporary file
        var body = "x".repeat(1024 * 1024);

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        write(message, body);

        assertEquals(body, client.toString(StandardCharsets.UTF_8));
        assertEquals(body, payload(manager));
    }

    @Test
    void streamsTheResponseWhenLoggingIsAsynchronous() throws Exception {
        var manager = new Manager(false);
        var message = message("application/json");

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        assertInstanceOf(org.apache.cxf.io.CacheAndWriteOutputStream.class, message.getContent(OutputStream.class));
        write(message, BODY);

        assertEquals(BODY, client.toString(StandardCharsets.UTF_8));
        assertTrue(payload(manager).contains(BODY));
    }

    @Test
    void sendsABinaryResponseWhenLoggingIsSynchronous() throws Exception {
        var manager = new Manager(true);
        var message = message("application/octet-stream");

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        write(message, BODY);

        assertEquals(BODY, client.toString(StandardCharsets.UTF_8));
        assertEquals("--- Binary Content ---\n", manager.stored.getFirst().getMessage().toString());
        assertSame(client, message.getContent(OutputStream.class));
    }

    @Test
    void sendsABinaryResponseWhenLoggingIsAsynchronous() throws Exception {
        var manager = new Manager(false);
        var message = message("image/png");

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        write(message, BODY);

        assertEquals(BODY, client.toString(StandardCharsets.UTF_8));
        assertEquals("--- Binary Content ---\n", manager.stored.getFirst().getMessage().toString());
    }

    @Test
    void failsTheResponseWhenSynchronousLoggingFails() throws Exception {
        var manager = new Manager(true);
        manager.failure = new StoreLogDataException("database is down");
        var message = message("application/json");

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        var out = message.getContent(OutputStream.class);
        out.write(BODY.getBytes(StandardCharsets.UTF_8));

        var fault = assertThrows(Fault.class, out::close);
        assertSame(manager.failure, fault.getCause());
        assertEquals(0, client.size(), "a response that was not logged is not sent");
    }

    @Test
    void logsAResponseWrittenAsCharacters() throws Exception {
        var manager = new Manager(true);
        var message = message("application/json");
        message.removeContent(OutputStream.class);
        var target = new StringWriter();
        message.setContent(Writer.class, target);

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
        try (var writer = message.getContent(Writer.class)) {
            writer.write(BODY);
        }

        assertEquals(BODY, target.toString());
        // the stored response is the body itself, as for a response written as bytes
        assertEquals(BODY, payload(manager));
        assertEquals("application/json", manager.stored.getFirst().getContentType().toString());
        assertSame(target, message.getContent(Writer.class));
    }

    @Test
    void marksAnErrorResponseAsAFault() throws Exception {
        for (var code : List.of(200, 204, 400, 422, 500)) {
            var manager = new Manager(false);
            var message = message("application/json");
            message.put(Message.RESPONSE_CODE, code);

            new CollectResponseMessageOutInterceptor(manager).handleMessage(message);
            write(message, BODY);

            assertEquals(List.of(code >= 400), manager.faults, "response " + code);
        }
    }

    @Test
    void ignoresAMessageWithoutBody() {
        var manager = new Manager(true);
        var message = message("application/json");
        message.removeContent(OutputStream.class);

        new CollectResponseMessageOutInterceptor(manager).handleMessage(message);

        assertTrue(manager.stored.isEmpty());
    }

    private Message message(String contentType) {
        var message = new MessageImpl();
        message.setExchange(new ExchangeImpl());
        message.put(Message.CONTENT_TYPE, contentType);
        message.put(Message.ENCODING, StandardCharsets.UTF_8.name());
        message.setContent(OutputStream.class, client);
        return message;
    }

    private static void write(Message message, String body) throws Exception {
        try (var out = message.getContent(OutputStream.class)) {
            assertNotNull(out);
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String payload(Manager manager) {
        return manager.stored.getFirst().getPayload().toString();
    }

    private static final class Manager implements StoreLogDataManager {
        private final boolean sync;
        private final List<LoggingMessage> stored = new ArrayList<>();
        private final List<Boolean> faults = new ArrayList<>();
        private Runnable onStore = () -> {
        };
        private StoreLogDataException failure;

        Manager(boolean sync) {
            this.sync = sync;
        }

        @Override
        public boolean isAtLeastOneSync(StoreLogData storeLogData) {
            return sync;
        }

        @Override
        public void store(StoreLogData storeLogData) throws StoreLogDataException {
            onStore.run();
            if (failure != null) {
                throw failure;
            }
            stored.add(storeLogData.getResponseMessage());
            faults.add(storeLogData.isFault());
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
