package org.openl.studio.projects.converter;

import javax.annotation.ParametersAreNonnullByDefault;

import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

import org.openl.rules.project.abstraction.ProjectStatus;

/**
 * Custom converter for {@link ProjectStatus} enum.
 *
 * @author Vladyslav Pikus
 */
@Component
@ParametersAreNonnullByDefault
public class ProjectStatusConverter implements Converter<String, ProjectStatus> {

    @Override
    public ProjectStatus convert(String source) {
        return source.isEmpty() ? null : parse(source);
    }

    /**
     * Reads a status by its name. {@code OPENED}, the former name of {@link ProjectStatus#VIEWING}, is read as it.
     *
     * @throws IllegalArgumentException when no status has the name
     */
    static ProjectStatus parse(String name) {
        return "OPENED".equals(name) ? ProjectStatus.VIEWING : ProjectStatus.valueOf(name);
    }
}
