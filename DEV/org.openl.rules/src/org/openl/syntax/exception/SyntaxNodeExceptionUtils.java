package org.openl.syntax.exception;

import lombok.extern.slf4j.Slf4j;

import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.ISyntaxNode;
import org.openl.util.text.ILocation;

@Slf4j
public final class SyntaxNodeExceptionUtils {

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
            message = "There is no index %s in the sequence".formatted(message);
        } else if (type == NullPointerException.class) {
            message = "The element is null.";
        } else if (type == NoClassDefFoundError.class && ex.getCause() != null) {
            message = "Cannot load type '%s'.".formatted(ex.getCause().getMessage());
        } else if (type == ClassCastException.class) {
            message = classCastMessage(message);
        }
        return message == null ? type.getSimpleName() : message;
    }

    private static String classCastMessage(String msg) {
        if (msg.startsWith("class ")) {
            msg = msg.substring("class ".length());
        }
        if (msg.contains(" (")) {
            msg = msg.substring(0, msg.indexOf(" ("));
        }
        var classFrom = msg.substring(0, msg.indexOf(' '));
        var classTo = msg.substring(msg.lastIndexOf(' ') + 1);
        return "Class '%s' cannot be cast to class '%s'.".formatted(classFrom, classTo);
    }
}
