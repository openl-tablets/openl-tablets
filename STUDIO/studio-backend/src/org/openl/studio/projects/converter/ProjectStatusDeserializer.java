package org.openl.studio.projects.converter;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import org.jspecify.annotations.Nullable;

import org.openl.rules.project.abstraction.ProjectStatus;

/**
 * Custom deserializer for {@link ProjectStatus} enum.
 *
 * @author Vladyslav Pikus
 */
public class ProjectStatusDeserializer extends JsonDeserializer<ProjectStatus> {

    @Override
    public @Nullable ProjectStatus deserialize(JsonParser parser, DeserializationContext ctx) throws IOException {
        var value = parser.getValueAsString();
        return value == null ? null : ProjectStatusConverter.parse(value);
    }
}
