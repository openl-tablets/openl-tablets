package org.openl.studio.projects.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.openl.rules.calc.SpreadsheetResultBeanPropertyNamingStrategy;

/**
 * How a project writes the results of its rules to JSON.
 *
 * <p>It belongs to the project the rules ran in. An execution keeps it, so its results are written the same way after
 * the session has opened another project.
 *
 * @param objectMapper   the mapper with the settings of the project
 * @param namingStrategy the strategy naming the steps of a spreadsheet result, or {@code null} when they keep their
 *                       names
 */
public record ResultFormat(@NonNull ObjectMapper objectMapper,
                           @Nullable SpreadsheetResultBeanPropertyNamingStrategy namingStrategy) {
}
