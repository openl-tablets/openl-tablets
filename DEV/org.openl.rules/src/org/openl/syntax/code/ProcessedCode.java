package org.openl.syntax.code;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import lombok.Getter;

import org.openl.binding.IBoundCode;
import org.openl.message.OpenLMessage;

/**
 * Class that used as a container and provides information about processed code.
 */
public class ProcessedCode {

    public ProcessedCode(IBoundCode boundCode,
                         Collection<OpenLMessage> allMessages,
                         Collection<OpenLMessage> messages) {
        this.boundCode = boundCode;
        this.allMessages = allMessages != null ? Collections.unmodifiableCollection(allMessages)
                : List.of();
        this.messages = messages != null ? Collections.unmodifiableCollection(messages) : List.of();
    }

    @Getter
    private final IBoundCode boundCode;

    @Getter
    private final Collection<OpenLMessage> allMessages;

    @Getter
    private final Collection<OpenLMessage> messages;
}
