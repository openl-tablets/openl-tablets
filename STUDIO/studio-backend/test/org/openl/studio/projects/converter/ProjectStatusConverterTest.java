package org.openl.studio.projects.converter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.studio.projects.model.ProjectStatusUpdateModel;

/**
 * A status is read by its name, both from a request parameter and from a request body, and {@code OPENED}, the former
 * name of {@code VIEWING}, is read as it.
 *
 * @author Yury Molchan
 */
class ProjectStatusConverterTest {

    private final ProjectStatusConverter converter = new ProjectStatusConverter();

    @Test
    void parameterIsReadByItsName() {
        assertEquals(ProjectStatus.EDITING, converter.convert("EDITING"));
        assertEquals(ProjectStatus.VIEWING, converter.convert("OPENED"));
        assertNull(converter.convert(""));
        assertThrows(IllegalArgumentException.class, () -> converter.convert("UNKNOWN"));
    }

    @Test
    void bodyIsReadByItsName() throws Exception {
        var json = new ObjectMapper();

        assertEquals(ProjectStatus.VIEWING,
                json.readValue("{\"status\":\"OPENED\"}", ProjectStatusUpdateModel.class).status());
        assertEquals(ProjectStatus.CLOSED,
                json.readValue("{\"status\":\"CLOSED\"}", ProjectStatusUpdateModel.class).status());
        assertNull(json.readValue("{\"status\":null}", ProjectStatusUpdateModel.class).status());
    }
}
