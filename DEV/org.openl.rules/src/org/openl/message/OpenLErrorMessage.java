package org.openl.message;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Objects;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.exception.OpenLException;
import org.openl.source.SourceRange;
import org.openl.util.StringUtils;

/**
 * Class defines error OpenL message abstraction. <code>OpenLErrorMessage</code> encapsulates {@link OpenLException}
 * object as source of message.
 */
public class OpenLErrorMessage extends OpenLMessage {

    @Getter
    private final OpenLException error;

    public OpenLErrorMessage(OpenLException error) {
        super(getOpenLExceptionMessage(error), Severity.ERROR);
        this.error = Objects.requireNonNull(error);
    }

    @Override
    public String toString() {
        var stringWriter = new StringWriter();
        var printWriter = new PrintWriter(stringWriter);

        printWriter.print(super.toString());
        printWriter.print("\r\n");

        var url = error.getSourceLocation();
        if (StringUtils.isNotEmpty(url)) {
            printWriter.print("    at " + url + "\r\n");
        }
        if (error.getCause() != null && error.getLocation() == null) {
            error.getCause().printStackTrace(printWriter);
        }

        printWriter.close();

        return stringWriter.toString();
    }

    @Override
    public String getSourceLocation() {
        return error.getSourceLocation();
    }

    @Override
    public @Nullable SourceRange getSourceRange() {
        return error.getSourceRange();
    }


    private static String getOpenLExceptionMessage(OpenLException ex) {

        if (!(ex instanceof Throwable t)) {
            return null;
        }

        var cause = ex;
        while (t != null) {
            if (t instanceof OpenLException exception) {
                cause = exception;
            }
            t = t.getCause();
        }

        return cause.getMessage();
    }
}
