package org.openl.rules.common.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;


/**
 * Implementation of Artefact Path.
 * <p>
 * Only absolute paths are supported now.
 */
public class ArtefactPathImpl {
    public static final char SEGMENT_DELIMITER = '/';
    private String stringValue;
    private final List<String> segments = new ArrayList<>();

    public ArtefactPathImpl(String pathAsString) {
        if (!pathAsString.isEmpty() && pathAsString.charAt(0) == SEGMENT_DELIMITER) {
            appendToSegments(pathAsString.substring(1));
        } else {
            appendToSegments(pathAsString);
        }
    }

    protected void appendToSegments(String pathAsString) {
        var len = pathAsString.length();
        var pos = 0;
        var end = 0;
        while (end < len) {
            end = pathAsString.indexOf(SEGMENT_DELIMITER, pos);
            if (end < 0) {
                end = len;
            }

            segments.add(pathAsString.substring(pos, end));

            pos = end + 1;
        }
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj || obj instanceof ArtefactPathImpl other && segments.equals(other.segments);
    }

    /**
     * Gets the path as a collection of segments.
     */
    public Collection<String> getSegments() {
        return segments;
    }

    /**
     * Gets the path as a single string: all the segments joined by the delimiter '/'.
     */
    public String getStringValue() {
        if (stringValue == null) {
            // All paths should be relative. See ArtefactPathImpl(String pathAsString) constructor
            stringValue = String.join(String.valueOf(SEGMENT_DELIMITER), segments);
        }

        return stringValue;
    }

    @Override
    public int hashCode() {
        return getStringValue().hashCode();
    }

}
