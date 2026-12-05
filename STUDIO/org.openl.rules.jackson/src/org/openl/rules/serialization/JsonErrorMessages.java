package org.openl.rules.serialization;

import java.util.Date;
import java.util.List;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import org.jspecify.annotations.Nullable;

/**
 * Builds sanitized, user-friendly messages for malformed JSON requests.
 *
 * <p>Raw Jackson messages are deliberately discarded. They expose internal class names, package paths, framework
 * details and generated OpenL bean names. The one message kept is of a refused attribute of the runtime context,
 * which OpenL writes for the caller.
 *
 * @author Yury Molchan
 */
public final class JsonErrorMessages {

    private JsonErrorMessages() {
    }

    /**
     * Describes the failure of reading a JSON request body.
     *
     * @param cause the Jackson failure, or any other cause
     * @return the message naming the failed field when it is known
     */
    public static String describe(@Nullable Throwable cause) {
        if (cause instanceof UnrecognizedPropertyException upe) {
            var field = formatPath(upe.getPath());
            return field.isEmpty() ? "Unknown field in request" : "Unknown field '%s'".formatted(field);
        }
        if (cause instanceof InvalidContextAttributeException attribute) {
            return attribute.getOriginalMessage();
        }
        if (cause instanceof InvalidFormatException ife) {
            var field = formatPath(ife.getPath());
            var typeName = friendlyType(ife.getTargetType());
            return field.isEmpty() ? "Invalid %s format".formatted(typeName)
                    : "Invalid %s format for field '%s'".formatted(typeName, field);
        }
        if (cause instanceof JsonMappingException jme) {
            var field = formatPath(jme.getPath());
            return field.isEmpty() ? "Invalid request body" : "Invalid value for field '%s'".formatted(field);
        }
        return "Request body is malformed";
    }

    private static String formatPath(List<JsonMappingException.Reference> path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        var sb = new StringBuilder();
        for (var ref : path) {
            var name = ref.getFieldName();
            if (name != null) {
                if (!sb.isEmpty()) {
                    sb.append('.');
                }
                sb.append(name);
            } else if (ref.getIndex() >= 0) {
                sb.append('[').append(ref.getIndex()).append(']');
            }
        }
        return sb.toString();
    }

    private static String friendlyType(Class<?> type) {
        return switch (type) {
            case Class<?> t when Date.class.isAssignableFrom(t) || t.getName().startsWith("java.time.") -> "date";
            case Class<?> t when t == Boolean.class || t == boolean.class -> "boolean";
            case Class<?> t when Number.class.isAssignableFrom(t) || t.isPrimitive() && t != char.class && t != void.class ->
                    "number";
            case Class<?> t when CharSequence.class.isAssignableFrom(t) || t == char.class || t == Character.class ->
                    "string";
            case Class<?> t when t.isEnum() -> "enum";
            case null, default -> "value";
        };
    }
}
