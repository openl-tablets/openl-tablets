package org.openl.rules.webstudio.web.repository.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.FileData;

class IndexedStateTest {

    /** A database numbers its versions, so another database under the same id has the same numbers. */
    @Test
    void aVersionWithAnotherDateIsAnotherState() {
        var known = state("Rules", "1", 1_000L);

        assertEquals(known, state("Rules", "1", 1_000L));
        assertNotEquals(known, state("Rules", "1", 2_000L));
        assertNotEquals(known, state("Rules", "2", 1_000L));
        assertNotEquals(known, state("Renamed", "1", 1_000L));
        assertEquals(new IndexedState("Rules", "1", null), state("Rules", "1", null));
    }

    private static IndexedState state(String name, String version, @Nullable Long changedAt) {
        var data = new FileData();
        data.setVersion(version);
        data.setModifiedAt(changedAt == null ? null : new Date(changedAt));
        var project = mock(AProject.class);
        when(project.getBusinessName()).thenReturn(name);
        when(project.getFileData()).thenReturn(data);
        return IndexedState.of(project);
    }
}
