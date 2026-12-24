package org.openl.rules.ruleservice.storelogdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

import org.apache.cxf.io.DelegatingInputStream;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CollectRequestMessageInInterceptorTest {

    private static final String BODY = "{\"driver\":\"John\"}";

    private final CollectRequestMessageInInterceptor interceptor = new CollectRequestMessageInInterceptor();

    @AfterEach
    void cleanUp() {
        StoreLogDataHolder.remove();
    }

    @Test
    void logsTheRequestAndKeepsItReadable() throws IOException {
        var message = message("application/json");
        message.setContent(InputStream.class, stream(BODY));
        message.put(Message.HTTP_REQUEST_METHOD, "POST");
        message.put(Message.REQUEST_URL, "http://localhost:8080/rules/calculate");
        message.put(Message.QUERY_STRING, "debug=true");

        interceptor.handleMessage(message);

        var logged = StoreLogDataHolder.get().getRequestMessage();
        assertEquals(BODY, logged.getPayload().toString());
        assertEquals("POST", logged.getHttpMethod().toString());
        assertEquals("application/json", logged.getContentType().toString());
        assertEquals("http://localhost:8080/rules/calculate?debug=true", logged.getAddress().toString());
        assertNotNull(StoreLogDataHolder.get().getIncomingMessageTime());
        assertEquals(BODY, read(message.getContent(InputStream.class)), "the service still reads the request");
        assertEquals(logged.getId(), message.get(CollectRequestMessageInInterceptor.ID_KEY));
        assertEquals(logged.getId(), message.getExchange().get(CollectRequestMessageInInterceptor.ID_KEY));
    }

    @Test
    void readsTheRequestInTheEncodingOfTheMessage() {
        var message = message("text/plain");
        message.put(Message.ENCODING, "UTF-16");
        message.setContent(InputStream.class, new ByteArrayInputStream("Gr\u00fc\u00dfe".getBytes(StandardCharsets.UTF_16)));

        interceptor.handleMessage(message);

        assertEquals("Gr\u00fc\u00dfe", StoreLogDataHolder.get().getRequestMessage().getPayload().toString());
    }

    @Test
    void restoresTheRequestOfADelegatingStream() throws IOException {
        var message = message("application/json");
        var delegating = new DelegatingInputStream(stream(BODY));
        message.setContent(InputStream.class, delegating);

        interceptor.handleMessage(message);

        assertSame(delegating, message.getContent(InputStream.class));
        assertEquals(BODY, read(delegating));
        assertEquals(BODY, StoreLogDataHolder.get().getRequestMessage().getPayload().toString());
    }

    @Test
    void logsARequestReadAsCharacters() throws IOException {
        var message = message("application/json");
        message.setContent(Reader.class, new StringReader(BODY));

        interceptor.handleMessage(message);

        assertEquals(BODY, StoreLogDataHolder.get().getRequestMessage().getPayload().toString());
        try (var reader = message.getContent(Reader.class)) {
            var text = new StringWriter();
            reader.transferTo(text);
            assertEquals(BODY, text.toString());
        }
    }

    @Test
    void doesNotReadABinaryRequest() {
        var message = message("application/octet-stream");
        var body = stream(BODY);
        message.setContent(InputStream.class, body);

        interceptor.handleMessage(message);

        var logged = StoreLogDataHolder.get().getRequestMessage();
        assertEquals("--- Binary Content ---\n", logged.getMessage().toString());
        assertEquals(0, logged.getPayload().length());
        assertSame(body, message.getContent(InputStream.class));
        assertEquals(BODY.length(), body.available(), "the request is left for the service");
    }

    @Test
    void logsAMessageOnce() {
        var message = message("application/json");
        message.setContent(InputStream.class, stream(BODY));
        interceptor.handleMessage(message);
        var first = StoreLogDataHolder.get().getRequestMessage();

        interceptor.handleFault(message);

        assertSame(first, StoreLogDataHolder.get().getRequestMessage());
    }

    @Test
    void startsANewRecordForANewRequest() {
        var left = StoreLogDataHolder.get();
        left.fault();
        left.getCustomValues().put("left", "by the previous request");
        var message = message("application/json");
        message.setContent(InputStream.class, stream(BODY));

        interceptor.handleMessage(message);

        var logged = StoreLogDataHolder.get();
        assertFalse(logged.isFault(), "a fault of the previous request does not mark this one");
        assertTrue(logged.getCustomValues().isEmpty());
        assertEquals(BODY, logged.getRequestMessage().getPayload().toString());
    }

    @Test
    void keepsTheRecordOfAMessageAlreadyLogged() {
        var message = message("application/json");
        message.setContent(InputStream.class, stream(BODY));
        interceptor.handleMessage(message);
        var logged = StoreLogDataHolder.get();

        interceptor.handleMessage(message);

        assertSame(logged, StoreLogDataHolder.get());
    }

    @Test
    void logsAFaultyRequest() {
        var message = message("application/json");
        message.setContent(InputStream.class, stream(BODY));

        interceptor.handleFault(message);

        assertEquals(BODY, StoreLogDataHolder.get().getRequestMessage().getPayload().toString());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "/services, /rules/calc, /services/rules/calc",
            "/rules/calc, /rules, /rules",
            "http://host/rules, null, http://host/rules",
            "http://host/rules, calc, http://host/rules",
            "null, /rules/calc, /rules/calc"})
    void resolvesTheAddressFromTheEndpoint(String endpoint, String requestUri, String address) {
        var message = message("application/json");
        message.put(Message.ENDPOINT_ADDRESS, endpoint);
        message.put(Message.REQUEST_URI, requestUri);

        interceptor.handleMessage(message);

        assertEquals(address, StoreLogDataHolder.get().getRequestMessage().getAddress().toString());
    }

    @Test
    void logsNoAddressWhenItIsUnknown() {
        interceptor.handleMessage(message("application/json"));

        assertEquals("", StoreLogDataHolder.get().getRequestMessage().getAddress().toString());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "image/png, true",
            "application/octet-stream, true",
            "application/json, false",
            "application/octet-stream;charset=UTF-8, false",
            "null, false"})
    void tellsBinaryContent(String contentType, boolean binary) {
        assertEquals(binary, CollectRequestMessageInInterceptor.isBinaryContent(contentType));
    }

    @Test
    void sharesTheIdOfTheExchange() {
        var request = message("application/json");
        var logged = CollectRequestMessageInInterceptor.newLoggingMessage(request, "Request");
        var response = new MessageImpl();
        response.setExchange(request.getExchange());
        response.put(Message.RESPONSE_CODE, 200);

        var answer = CollectRequestMessageInInterceptor.newLoggingMessage(response, "Response");

        assertEquals(logged.getId(), answer.getId());
        assertEquals("200", answer.getResponseCode().toString());
        assertTrue(answer.getContentType().isEmpty());
        assertFalse(logged.getId().isEmpty());
        assertNull(response.get(CollectRequestMessageInInterceptor.ID_KEY));
    }

    private static Message message(String contentType) {
        var message = new MessageImpl();
        message.setExchange(new ExchangeImpl());
        message.put(Message.CONTENT_TYPE, contentType);
        return message;
    }

    private static ByteArrayInputStream stream(String body) {
        return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(InputStream stream) throws IOException {
        return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
}
