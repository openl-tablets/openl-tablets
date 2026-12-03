package org.openl.binding.impl;

import java.util.Objects;

import lombok.Getter;

import org.openl.syntax.impl.IdentifierNode;
import org.openl.util.text.TextInfo;

/**
 * @author nsamatov.
 */
public class SimpleNodeUsage implements NodeUsage {
    @Getter
    private final int start;
    @Getter
    private final int end;
    @Getter
    private final String description;
    @Getter
    private final String uri;
    @Getter
    private final NodeType nodeType;

    /**
     * @param end the ending index position, exclusive
     */
    public SimpleNodeUsage(int start, int end, String description, String uri, NodeType nodeType) {
        this.start = start;
        this.end = end;
        this.description = description;
        this.uri = uri;
        this.nodeType = nodeType;
    }

    public SimpleNodeUsage(IdentifierNode identifierNode,
                           String description,
                           String uri,
                           NodeType nodeType) {
        this.nodeType = nodeType;
        this.start = identifierNode.getLocation()
                .getStart()
                .getAbsolutePosition(new TextInfo(identifierNode.getIdentifier()));
        this.end = identifierNode.getLocation()
                .getEnd()
                .getAbsolutePosition(new TextInfo(identifierNode.getIdentifier()));
        this.description = description;
        this.uri = uri;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        var that = (SimpleNodeUsage) o;
        return start == that.start && end == that.end && Objects.equals(description, that.description) && Objects
                .equals(uri, that.uri) && nodeType == that.nodeType;
    }

    @Override
    public int hashCode() {
        return Objects.hash(start, end, description, uri, nodeType);
    }
}
