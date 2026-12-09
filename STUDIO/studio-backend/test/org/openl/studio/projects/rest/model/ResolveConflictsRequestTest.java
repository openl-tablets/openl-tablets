package org.openl.studio.projects.rest.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;

import org.openl.studio.projects.model.merge.ConflictResolutionStrategy;

/**
 * Each resolution of a request is validated, so an incomplete one is refused before the merge reads it.
 *
 * @author Yury Molchan
 */
class ResolveConflictsRequestTest {

    @Test
    void acceptsCompleteResolutions() {
        assertEquals(List.of(),
                violations(new FileConflictResolution("rules/Rates.xlsx", ConflictResolutionStrategy.OURS, null)));
    }

    @Test
    void refusesAResolutionWithoutAStrategy() {
        assertEquals(List.of("resolutions[0].strategy"),
                violations(new FileConflictResolution("rules/Rates.xlsx", null, null)));
    }

    @Test
    void refusesAResolutionWithABlankFilePath() {
        assertEquals(List.of("resolutions[0].filePath"),
                violations(new FileConflictResolution(" ", ConflictResolutionStrategy.THEIRS, null)));
    }

    @Test
    void refusesAMissingResolution() {
        assertEquals(List.of("resolutions[0].<list element>"), violations((FileConflictResolution) null));
    }

    private static List<String> violations(FileConflictResolution... resolutions) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var request = new ResolveConflictsRequest(Arrays.asList(resolutions), null);
            var found = factory.getValidator().validate(request);
            assertTrue(found.size() <= 1, found::toString);
            return found.stream().map(ConstraintViolation::getPropertyPath).map(Object::toString).toList();
        }
    }
}
