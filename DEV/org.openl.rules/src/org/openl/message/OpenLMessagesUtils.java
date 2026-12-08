package org.openl.message;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.exception.ExceptionUtils;

import org.openl.exception.OpenLCompilationException;
import org.openl.exception.OpenLException;
import org.openl.syntax.ISyntaxNode;

public final class OpenLMessagesUtils {

    private OpenLMessagesUtils() {
    }

    public static OpenLMessage newErrorMessage(String summary) {
        return new OpenLMessage(summary, Severity.ERROR);
    }

    public static OpenLMessage newWarnMessage(String summary) {
        return new OpenLMessage(summary, Severity.WARN);
    }

    public static Collection<OpenLMessage> newErrorMessages(OpenLCompilationException[] errors) {
        if (errors != null) {
            var messages = new ArrayList<OpenLMessage>();
            for (OpenLCompilationException error : errors) {
                OpenLMessage message = newErrorMessage(error);
                messages.add(message);
            }
            return messages;
        }
        return List.of();
    }

    public static OpenLMessage newWarnMessage(String message, ISyntaxNode source) {
        return new OpenLWarnMessage(message, source);
    }

    public static OpenLMessage newErrorMessage(OpenLCompilationException error) {
        return new OpenLErrorMessage(error);
    }

    public static List<OpenLMessage> newErrorMessages(Throwable exception) {
        var messages = new ArrayList<OpenLMessage>();

        if (exception instanceof OpenLException openLException) {
            var errorMessage = new OpenLErrorMessage(openLException);
            messages.add(errorMessage);
        } else {
            var message = new OpenLMessage(ExceptionUtils.getRootCauseMessage(exception), Severity.ERROR);
            messages.add(message);
        }

        return messages;
    }

    private static Map<Severity, Collection<OpenLMessage>> groupMessagesBySeverity(Collection<OpenLMessage> messages) {
        var groupedMessagesMap = new EnumMap<Severity, Collection<OpenLMessage>>(Severity.class);

        for (OpenLMessage message : messages) {
            var severity = message.getSeverity();
            var groupedMessages = groupedMessagesMap.computeIfAbsent(severity,
                    k -> new ArrayList<>());
            groupedMessages.add(message);
        }

        return groupedMessagesMap;
    }

    public static Collection<OpenLMessage> filterMessagesBySeverity(Collection<OpenLMessage> messages,
                                                                    Severity severity) {
        var groupedMessagesMap = groupMessagesBySeverity(messages);
        Collection<OpenLMessage> groupedMessages = groupedMessagesMap.get(severity);

        if (groupedMessages != null) {
            return groupedMessages;
        }

        return List.of();
    }
}
