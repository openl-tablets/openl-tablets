package org.openl.rules.serialization;

import java.io.Serial;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;

/**
 * A value of an attribute of the runtime context that its dimension does not take: a code out of the list of values,
 * a text that does not match the pattern, or a value of another type.
 *
 * <p>Its message is written for the caller of a service: it names the attribute and the value and tells why the
 * value is refused. It holds no class name, so it is safe to answer a request with.
 *
 * @author Yury Molchan
 */
// The parents are those of the exception of Jackson this one is a kind of.
@SuppressWarnings("java:S110")
public final class InvalidContextAttributeException extends InvalidFormatException {

    @Serial
    private static final long serialVersionUID = 1L;

    InvalidContextAttributeException(JsonParser parser, String message, Object value, Class<?> type) {
        super(parser, message, value, type);
    }
}
