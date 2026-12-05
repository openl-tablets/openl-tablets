package org.openl.studio.projects.service.tables;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.properties.model.Value;
import org.openl.rules.ui.ProjectModel;
import org.openl.studio.projects.model.tables.TableProperty;

/**
 * Verifies that OpenL Studio reads the tables of a project by the business properties the project declares in its
 * folder {@code business-properties}.
 *
 * <p>The project of the fixture declares the dimension {@code channel} with two codes, and holds two versions of
 * one rule that differ by it.
 *
 * @author Yury Molchan
 */
class BusinessPropertiesTablesTest {

    private ProjectModel model;

    @BeforeEach
    void writeProject(@TempDir Path project) throws IOException {
        var folder = Files.createDirectories(project.resolve("business-properties"));
        Files.writeString(folder.resolve("channel.properties"), "~displayName=Sales channel\nWEB=Web\nAGENT=Agent\n");
        model = TableTestProjects.projectModel(project, "Rules", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Rules String hello()");
            TableTestProjects.row(sheet, 2, 1, "properties", "channel", "WEB");
            TableTestProjects.row(sheet, 3, 1, "", "On the web");

            TableTestProjects.row(sheet, 5, 1, "Rules String hello()");
            TableTestProjects.row(sheet, 6, 1, "properties", "channel", "AGENT");
            TableTestProjects.row(sheet, 7, 1, "", "By an agent");
        });
    }

    @Test
    void theModelOfTheProjectIsReadFromItsCompiledModule() {
        var channel = model.getPropertyModel().dimension("channel");

        assertNotNull(channel);
        assertEquals(List.of(new Value("WEB", "Web"), new Value("AGENT", "Agent")), channel.values());
        assertNotNull(model.getPropertyDefinitions().byName("channel"));
    }

    @Test
    void aTableIsDescribedByAPropertyOfTheProject() {
        var details = new TableDetailsServiceImpl().read(version("WEB"));

        var channel = details.groups()
                .stream()
                .flatMap(group -> group.properties().stream())
                .filter(property -> "channel".equals(property.name()))
                .findFirst()
                .orElseThrow();
        assertEquals("Sales channel", channel.displayName());
        assertEquals("WEB", channel.value());
        // The table already shows the property, so it is not offered again; the built-in ones still are.
        assertFalse(details.available().contains("channel"));
        assertTrue(details.available().contains("state"));
    }

    @Test
    void aPropertyOfTheProjectIsWritableAndTellsTheVersionsApart() {
        var table = version("AGENT");
        var definitions = OpenLTableUtils.definitionsOf(table);

        assertTrue(TablePropertyRules.writable(definitions, table.getType()).contains("channel"));
        assertEquals(List.of("channel"), List.copyOf(OpenLTableUtils.dimensionsOf(table.getProperties()).keySet()));
        assertEquals(List.of(new TableProperty("channel", "AGENT")),
                new TablePropertiesServiceImpl(null, null).read(table));
        var versions = new TableVersionService();
        assertFalse(versions.sameGroup(version("WEB").getProperties(),
                versions.declaredDimensions(definitions, Map.of("channel", new String[]{"AGENT"}))));
    }

    private IOpenLTable version(String channel) {
        return model.getAllTableSyntaxNodes()
                .stream()
                .<IOpenLTable>map(TableSyntaxNodeAdapter::new)
                .filter(table -> table.getProperties() != null
                        && table.getProperties().getPropertyValue("channel") instanceof String[] codes
                        && List.of(codes).contains(channel))
                .findFirst()
                .orElseThrow();
    }
}
