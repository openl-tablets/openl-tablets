package org.openl.syntax.exception;

import java.util.regex.Pattern;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.codehaus.groovy.control.MultipleCompilationErrorsException;
import org.codehaus.groovy.control.messages.Diagnostic;
import org.jspecify.annotations.Nullable;

import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.ISyntaxNode;
import org.openl.util.FileUtils;
import org.openl.util.text.ILocation;

@Slf4j
public final class SyntaxNodeExceptionUtils {

    /**
     * The message the JVM gives a failed cast: {@code class A cannot be cast to class B (...)}.
     */
    private static final Pattern CLASS_CAST = Pattern.compile("(?:class )?(\\S+) cannot be cast to (?:class )?(\\S+)");

    /**
     * The message the JVM gives an index out of the bounds of an array: {@code Index 5 out of bounds for length 3}, or
     * the index alone in the older form.
     */
    private static final Pattern ARRAY_INDEX = Pattern
            .compile("(?:Index |Array index out of range: )?(-?\\d+)(?: out of bounds for length \\d+)?");

    private SyntaxNodeExceptionUtils() {
    }

    public static SyntaxNodeException createError(String message, IOpenSourceCodeModule source) {
        return createError(message, null, null, source);
    }

    public static SyntaxNodeException createError(String message, ISyntaxNode syntaxNode) {
        return createError(message, null, syntaxNode);
    }

    public static SyntaxNodeException createError(String message,
                                                  Throwable ex,
                                                  ILocation location,
                                                  IOpenSourceCodeModule source) {
        log.debug(message, ex);
        return new SyntaxNodeException(message, ex, location, source);
    }

    public static SyntaxNodeException createError(Throwable ex, ILocation location, IOpenSourceCodeModule source) {
        return createError(formatErrorMessage(ex), ex, location, source);
    }

    public static SyntaxNodeException createError(String message, Throwable ex, ISyntaxNode syntaxNode) {
        log.debug(message, ex);
        return new SyntaxNodeException(message, ex, syntaxNode);
    }

    public static SyntaxNodeException createError(Throwable ex, ISyntaxNode syntaxNode) {
        return createError(formatErrorMessage(ex), ex, syntaxNode);
    }

    private static String formatErrorMessage(Throwable ex) {
        var type = ex.getClass();
        var message = ex.getMessage();
        if (type == ArrayIndexOutOfBoundsException.class) {
            message = arrayIndexMessage(message);
        } else if (type == NullPointerException.class) {
            message = "The element is null.";
        } else if (type == NoClassDefFoundError.class && ex.getCause() != null) {
            message = "Cannot load type '%s'.".formatted(ex.getCause().getMessage());
        } else if (type == ClassCastException.class) {
            message = classCastMessage(message);
        } else if (ex instanceof MultipleCompilationErrorsException groovyErrors) {
            message = groovyMessage(groovyErrors);
        }
        return message == null ? type.getSimpleName() : message;
    }

    /**
     * The errors of a Groovy script, one on a line, each with its cause and, when known, the name of its file and its
     * place.
     *
     * <p>The text that Groovy gives also has the full path of the script on the server, a piece of its code or a stack
     * trace.
     */
    private static String groovyMessage(MultipleCompilationErrorsException ex) {
        return ex.getErrorCollector()
                .getErrors()
                .stream()
                .map(error -> groovyErrorMessage(error.toDiagnostic()))
                .collect(Collectors.joining("\n"));
    }

    private static String groovyErrorMessage(Diagnostic error) {
        var text = error.text().strip();
        if (error.file() == null) {
            return text;
        }
        var file = FileUtils.getName(error.file());
        return error.line() > 0
                ? "%s: %d: %s @ line %d, column %d.".formatted(file, error.line(), text, error.line(), error.column())
                : "%s: %s".formatted(file, text);
    }

    private static @Nullable String arrayIndexMessage(@Nullable String msg) {
        if (msg == null) {
            return null;
        }
        var matcher = ARRAY_INDEX.matcher(msg);
        return matcher.matches() ? "There is no index %s in the sequence".formatted(matcher.group(1)) : msg;
    }

    private static @Nullable String classCastMessage(@Nullable String msg) {
        if (msg == null) {
            return null;
        }
        var matcher = CLASS_CAST.matcher(msg);
        if (!matcher.lookingAt()) {
            return msg;
        }
        return "Class '%s' cannot be cast to class '%s'.".formatted(matcher.group(1), matcher.group(2));
    }
}
