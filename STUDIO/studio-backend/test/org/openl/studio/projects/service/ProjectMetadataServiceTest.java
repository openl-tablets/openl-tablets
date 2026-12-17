package org.openl.studio.projects.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

import lombok.Getter;
import lombok.Setter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.CompiledOpenClass;
import org.openl.rules.lang.xls.types.DatatypeOpenClass;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.table.properties.def.DefaultPropertyDefinitions;
import org.openl.rules.table.properties.def.TablePropertyDefinition;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.rules.ui.ProjectModel;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.model.ProjectTypeFieldView;
import org.openl.studio.projects.model.ProjectTypeKind;
import org.openl.studio.projects.model.ProjectTypeView;
import org.openl.studio.projects.model.PropertyDefinitionView;
import org.openl.studio.projects.model.PropertyValueView;
import org.openl.studio.projects.model.files.FileNode;
import org.openl.studio.projects.model.files.FolderNode;
import org.openl.studio.projects.service.files.FileCriteriaQuery;
import org.openl.studio.projects.service.files.FileRoot;
import org.openl.studio.projects.service.files.FileViewMode;
import org.openl.studio.projects.service.files.ProjectFileRootFactory;
import org.openl.studio.projects.service.files.ProjectFilesService;
import org.openl.studio.projects.service.tables.TableTestProjects;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

class ProjectMetadataServiceTest {

    private static final PropertyModel BUILT_IN = PropertyModel.builtIn();

    private final ProjectFilesService projectFilesService = mock(ProjectFilesService.class);
    private final ProjectFileRootFactory projectFileRootFactory = mock(ProjectFileRootFactory.class);
    private final RulesProject project = mock(RulesProject.class);
    private final FileRoot root = mock(FileRoot.class);

    private final ProjectMetadataService service =
            new ProjectMetadataService(projectFilesService, projectFileRootFactory);

    @Test
    void listsTheTypesOfAProjectAsTheCompilerResolvedThem() {
        var model = mock(ProjectModel.class);
        when(model.getCompiledOpenClass())
                .thenReturn(new RulesEngineFactory<>("test/rules/EPBDS-16427/Types.xlsx").getCompiledOpenClass());

        var types = service.getTypes(model);

        // By name; a spreadsheet result is not among them, as no table is written of one.
        assertEquals(List.of("Address", "Base", "Country", "Driver", "Policy", "Vehicle"),
                types.stream().map(ProjectTypeView::name).toList());
        var policy = type(types, "Policy");
        assertEquals(ProjectTypeKind.DATATYPE, policy.kind());
        // The inherited field comes first, then the declared ones, a collection told apart.
        assertEquals(List.of(new ProjectTypeFieldView("id", "String", false),
                new ProjectTypeFieldView("number", "String", false),
                new ProjectTypeFieldView("address", "Address", false),
                new ProjectTypeFieldView("drivers", "Driver[]", true),
                new ProjectTypeFieldView("country", "Country", false)), policy.fields());
        assertTrue(policy.values().isEmpty());
        // A datatype laid out across the sheet has its fields read as the binder reads them.
        assertEquals(List.of("make", "year", "used", "color"),
                type(types, "Vehicle").fields().stream().map(ProjectTypeFieldView::name).toList());
        assertEquals(List.of("String", "Integer", "Boolean", "String"),
                type(types, "Vehicle").fields().stream().map(ProjectTypeFieldView::type).toList());
        var country = type(types, "Country");
        assertEquals(ProjectTypeKind.VOCABULARY, country.kind());
        assertEquals(List.of("US", "CA"), country.values());
        assertTrue(country.fields().isEmpty());
    }

    @Test
    void answersEachNameOnceForTheTypeTheRulesMeanByIt() {
        // Two datatypes of one name in different packages: the module knows both, by their Java names, and resolves
        // the name to one of them.
        var meant = new DatatypeOpenClass("Address", "org.provider");
        var other = new DatatypeOpenClass("Address", "org.consumer");
        var openClass = mock(IOpenClass.class);
        when(openClass.getTypes()).thenReturn(List.of(other, meant));
        when(openClass.findType("Address")).thenReturn(meant);
        var compiled = mock(CompiledOpenClass.class);
        when(compiled.getOpenClassWithErrors()).thenReturn(openClass);
        var model = mock(ProjectModel.class);
        when(model.getCompiledOpenClass()).thenReturn(compiled);

        var types = service.getTypes(model);

        assertEquals(List.of("Address"), types.stream().map(ProjectTypeView::name).toList());
    }

    @Test
    void listsOnlyTheFieldsATableMaySetOfADatatypeExtendingAJavaClass() {
        var datatype = new DatatypeOpenClass("Car", "org.test");
        datatype.setSuperClass(JavaOpenClass.getOpenClass(Vehicle.class));
        var openClass = mock(IOpenClass.class);
        when(openClass.getTypes()).thenReturn(List.of(datatype));
        when(openClass.findType("Car")).thenReturn(datatype);
        var compiled = mock(CompiledOpenClass.class);
        when(compiled.getOpenClassWithErrors()).thenReturn(openClass);
        var model = mock(ProjectModel.class);
        when(model.getCompiledOpenClass()).thenReturn(compiled);

        var car = type(service.getTypes(model), "Car");

        // Neither the class of the Java parent nor its read-only id is a field a Data or a Test table can set.
        assertEquals(List.of(new ProjectTypeFieldView("make", "String", false)), car.fields());
    }

    /** A Java class a datatype extends: one property to set, two only to read. */
    @Getter
    @Setter
    public static class Vehicle {
        private String make;

        public String getId() {
            return "V-" + make;
        }
    }

    @Test
    void namesTheModuleFolderOfATypeWrittenInAMarkdownFile(@TempDir Path project) throws IOException {
        Files.writeString(project.resolve("rules.xml"), """
                <project>
                    <name>Drivers</name>
                    <modules>
                        <module>
                            <name>Drivers</name>
                            <rules-root path="rules/Drivers"/>
                        </module>
                    </modules>
                </project>
                """);
        Files.createDirectories(project.resolve("rules/Drivers"));
        Files.writeString(project.resolve("rules/Drivers/Driver.md"), """
                ---
                table: Datatype Driver
                ---

                | String  | name |
                |---------|------|
                | Integer | age  |
                """);

        var driver = type(service.getTypes(TableTestProjects.projectModel(project)), "Driver");

        assertEquals("Drivers", driver.module());
        assertEquals(List.of(new ProjectTypeFieldView("name", "String", false),
                new ProjectTypeFieldView("age", "Integer", false)), driver.fields());
    }

    @Test
    void namesNoTypeOfAProjectNotCompiled() {
        assertTrue(service.getTypes(mock(ProjectModel.class)).isEmpty());
    }

    @Test
    void describesWhatAValueOfEachPropertyLooksLike() {
        var properties = service.getProperties(null, BUILT_IN);

        // A dimension property offers the values of its enum, several at a time.
        var state = property(properties, "state");
        assertEquals("enum", state.type());
        assertTrue(state.multiple());
        assertTrue(state.values().contains(new PropertyValueView("AL", "Alabama")));
        // One value out of the same kind of list.
        var origin = property(properties, "origin");
        assertEquals("enum", origin.type());
        assertFalse(origin.multiple());
        assertFalse(origin.values().isEmpty());

        assertEquals("date", property(properties, "effectiveDate").type());
        assertEquals("boolean", property(properties, "failOnMiss").type());
        // Text, whatever the values a description of it suggests: OpenL types `scope` as a string.
        assertEquals("text", property(properties, "scope").type());
        assertTrue(property(properties, "category").values().isEmpty());
    }

    @Test
    void offersTheBusinessPropertiesAProjectDeclares() {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "~displayName=Sales channel\nWEB=Web\nAGENT=Agent\n");
        files.put("country.properties", "US=United States\nXK=Kosovo\n");
        files.put("policy.properties", "@type=String\n@is=policy\n@pattern=P-\\\\d+\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n");
        var model = PropertyModelLoader.load(List.of(BUILT_IN), files);

        var properties = service.getProperties("Rules", model);

        // A list of the project is offered as its codes, in the order of the file.
        var channel = property(properties, "channel");
        assertEquals("Sales channel", channel.displayName());
        assertEquals("enum", channel.type());
        assertTrue(channel.multiple());
        assertTrue(channel.dimensional());
        assertEquals(List.of(new PropertyValueView("WEB", "Web"), new PropertyValueView("AGENT", "Agent")),
                channel.values());
        // A built-in dimension the project gave a list of its own offers that list.
        assertEquals(List.of(new PropertyValueView("US", "United States"), new PropertyValueView("XK", "Kosovo")),
                property(properties, "country").values());
        assertEquals("text", property(properties, "policy").type());
        // A dialog refuses what the dimension would: its pattern, and a text that is no whole number.
        assertEquals("P-\\d+", property(properties, "policy").pattern());
        assertEquals("-?[0-9]+", property(properties, "minAge").pattern());
        // The built-in properties stay, and a project with no folder is answered with them alone.
        assertEquals("enum", property(properties, "state").type());
        assertEquals(properties.size() - 3, service.getProperties("Rules", BUILT_IN).size());
        assertEquals(service.getProperties(null, BUILT_IN).size() + 3,
                service.getProperties(null, model).size());
    }

    /** The values of an enum come in the alphabetical order of their names, whatever the order of their codes. */
    @Test
    void listsTheValuesOfAnEnumByTheirNames() {
        var countries = property(service.getProperties(null, BUILT_IN), "country").values();

        assertEquals(new PropertyValueView("AL", "Albania"), countries.getFirst());
        assertEquals(countries.stream().map(PropertyValueView::value).sorted(String.CASE_INSENSITIVE_ORDER).toList(),
                countries.stream().map(PropertyValueView::value).toList());
    }

    @Test
    void namesAndGroupsPropertiesTheWayTableDetailsDoes() {
        var properties = service.getProperties("Rules", BUILT_IN);

        var state = property(properties, "state");
        assertEquals("US States", state.displayName());
        assertEquals("Business Dimension", state.group());
        assertTrue(state.dimensional());

        var version = property(properties, "version");
        assertEquals("Version", version.displayName());
        assertEquals("Version", version.group());
        assertFalse(version.dimensional());

        // The pattern the compiler validates the property with, so a dialog refuses what the module would refuse.
        assertEquals("([a-zA-Z_][a-zA-Z0-9_]*)", property(properties, "id").pattern());
        assertNull(property(properties, "category").pattern());
        // The version is three numbers, as the compiler checks it.
        assertEquals("([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})", version.pattern());

        assertEquals("true", property(properties, "active").defaultValue());
        assertNull(version.defaultValue());
    }

    @Test
    void offersOnlyPropertiesAPropertiesTableMayDeclare() {
        // A Properties table declares nothing on itself: asked for that kind, the dictionary is of its contents.
        var names = service.getProperties("Properties", BUILT_IN).stream().map(PropertyDefinitionView::name).toList();

        // Stamped by OpenL Studio, never typed.
        assertFalse(names.contains("createdBy"));
        assertFalse(names.contains("modifiedOn"));
        // Allowed on a table only, so a Properties table declaring one fails to compile.
        assertFalse(names.contains("description"));
        assertFalse(names.contains("active"));
        assertTrue(names.containsAll(List.of("scope", "category")));
    }

    @Test
    void offersPropertiesForTheRequestedTableTypeAndLevel() {
        var rules = service.getProperties("Rules", BUILT_IN).stream().map(PropertyDefinitionView::name).toList();
        var spreadsheet = service.getProperties("Spreadsheet", BUILT_IN).stream().map(PropertyDefinitionView::name).toList();

        assertTrue(rules.containsAll(List.of("version", "active", "failOnMiss")));
        assertFalse(rules.contains("scope"));
        assertFalse(rules.contains("autoType"));
        assertTrue(spreadsheet.containsAll(List.of("version", "active", "autoType")));
        assertFalse(spreadsheet.contains("scope"));
        assertFalse(spreadsheet.contains("failOnMiss"));
    }

    @Test
    void offersEveryPropertyATableMayCarryWhenAskedForNoKind() {
        var names = service.getProperties(null, BUILT_IN).stream().map(PropertyDefinitionView::name).toList();

        // Written on a table, declared for it by a Properties table, or stamped by OpenL Studio: a search across
        // tables of every kind may narrow by any of them.
        assertTrue(names.containsAll(List.of("description", "tags", "id", "active", "scope", "createdBy")));
    }

    @Test
    void leavesADeprecatedPropertyOut() {
        var deprecated = Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
                .filter(definition -> definition.getDeprecation() != null)
                .map(TablePropertyDefinition::getName)
                .toList();
        var names = service.getProperties(null, BUILT_IN).stream().map(PropertyDefinitionView::name).toList();

        assertFalse(deprecated.isEmpty(), "the dictionary keeps a deprecated property to leave out");
        assertTrue(deprecated.stream().noneMatch(names::contains));
    }

    @Test
    void rejectsAnUnknownTableType() {
        assertThrows(BadRequestException.class, () -> service.getProperties("Unknown", BUILT_IN));
    }

    @Test
    void readsSheetNamesOffTheModuleWorkbook() throws Exception {
        stubWorkbook("Rules", "Data");

        assertEquals(List.of("Rules", "Data"), service.getSheets(project, "rules/Main.xlsx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"rules/Rating", "rules/Rating/", "./rules/Rating"})
    void readsTheFoldersOfAModuleOfMarkdownFilesAsItsSheets(String modulePath) {
        when(projectFileRootFactory.of(project)).thenReturn(root);
        var files = FileCriteriaQuery.builder().basePath("rules/Rating").extension("md").build();
        when(projectFilesService.getResources(root, files, true, FileViewMode.FLAT, null)).thenReturn(List.of(
                FolderNode.builder().path("rules/Rating/Factors").build(),
                markdownFile("rules/Rating/Factors", "ageFactor.md"),
                markdownFile("rules/Rating/Premium", "base.md"),
                markdownFile("rules/Rating", "premium.md"),
                markdownFile("rules/Rating", "discount.md")));

        // The module folder first: a new table goes there unless the reader names another
        assertEquals(List.of("Rating", "Factors", "Premium"), service.getSheets(project, modulePath));
    }

    @Test
    void reportsAModuleWorkbookItCannotRead() throws Exception {
        var resource = mock(AProjectResource.class);
        when(resource.getContent()).thenReturn(new ByteArrayInputStream("not a workbook".getBytes()));
        when(projectFileRootFactory.of(project)).thenReturn(root);
        when(projectFilesService.getResource(root, "rules/Main.xlsx", null)).thenReturn(resource);

        assertThrows(BadRequestException.class, () -> service.getSheets(project, "rules/Main.xlsx"));
    }

    private static FileNode markdownFile(String folder, String name) {
        return FileNode.builder().path(folder + "/" + name).build();
    }

    private static PropertyDefinitionView property(List<PropertyDefinitionView> properties, String name) {
        return properties.stream()
                .filter(property -> name.equals(property.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No '%s' property is offered".formatted(name)));
    }

    private void stubWorkbook(String... sheets) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var workbook = new XSSFWorkbook()) {
            for (var sheet : sheets) {
                workbook.createSheet(sheet);
            }
            workbook.write(bytes);
        }
        var resource = mock(AProjectResource.class);
        when(resource.getContent()).thenReturn(new ByteArrayInputStream(bytes.toByteArray()));
        when(projectFileRootFactory.of(project)).thenReturn(root);
        when(projectFilesService.getResource(root, "rules/Main.xlsx", null)).thenReturn(resource);
    }

    private static ProjectTypeView type(List<ProjectTypeView> types, String name) {
        return types.stream().filter(type -> type.name().equals(name)).findFirst().orElseThrow();
    }
}
