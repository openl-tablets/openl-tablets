package org.openl.studio.projects.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLErrorMessage;
import org.openl.message.OpenLFileMessage;
import org.openl.message.OpenLLintMessage;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLWarnMessage;
import org.openl.message.Severity;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.instantiation.IDependencyLoader;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGrid;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.webstudio.dependencies.MavenDependencyResolver;
import org.openl.rules.webstudio.dependencies.WebStudioWorkspaceRelatedDependencyManager;
import org.openl.rules.workspace.ProjectIds;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.SourceRange;
import org.openl.source.impl.CompositeSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.source.impl.SubTextSourceCodeModule;
import org.openl.studio.dependencies.service.MavenCoordinates;
import org.openl.studio.projects.model.project.status.FilePlace;
import org.openl.studio.projects.model.project.status.LocalizationFileMessageSource;
import org.openl.studio.projects.model.project.status.MessagePositions;
import org.openl.studio.projects.model.project.status.ModuleMessageSource;
import org.openl.studio.projects.model.project.status.TableMessageSource;
import org.openl.studio.projects.model.project.status.TextSpot;
import org.openl.syntax.ISyntaxNode;
import org.openl.util.TextRange;
import org.openl.util.text.LocationUtils;

class DetailedMessageDescriptionMapperImplTest {

    private final DetailedMessageDescriptionMapperImpl mapper = new DetailedMessageDescriptionMapperImpl();

    private ProjectModel model;

    @BeforeEach
    void setUp() {
        model = mock(ProjectModel.class);
        when(model.getAllTableSyntaxNodes()).thenReturn(Set.of());
        when(model.getWebStudioWorkspaceDependencyManager()).thenReturn(null);
    }

    /** A module of the workspace, named and sitting at the location its tables are addressed under. */
    private static Module module(String name, String uri) {
        var module = mock(Module.class);
        when(module.getName()).thenReturn(name);
        when(module.getRulesRootPath()).thenReturn(uri);
        when(module.getRelativeUri()).thenReturn(uri);
        return module;
    }

    /** A workspace that has compiled the given modules, as the dependency loaders report them. */
    private static WebStudioWorkspaceRelatedDependencyManager workspaceOf(Module... modules) {
        var loaders = Arrays.stream(modules).map(module -> {
            var loader = mock(IDependencyLoader.class);
            when(loader.isProjectLoader()).thenReturn(false);
            when(loader.getModule()).thenReturn(module);
            return loader;
        }).toList();
        var dependencyManager = mock(WebStudioWorkspaceRelatedDependencyManager.class);
        when(dependencyManager.getDependencyLoaders()).thenReturn(List.copyOf(loaders));
        return dependencyManager;
    }

    private static OpenLMessage message(String sourceLocation) {
        var message = mock(OpenLMessage.class);
        when(message.getSourceLocation()).thenReturn(sourceLocation);
        when(message.getSeverity()).thenReturn(Severity.ERROR);
        return message;
    }

    /** The URI of a cell of column C of the workbook the tables of these tests are in. */
    private static String cellC(int row) {
        return "file:/wb.xlsx?sheet=Sheet1&cell=C" + row;
    }

    /**
     * A compilation error raised about a piece of the rule a cell at C5 holds after its '=', the way the compiler
     * reports one: the piece ends at its last character.
     */
    private static OpenLMessage errorAbout(String cellText, int from, int to) {
        var rule = new SubTextSourceCodeModule(new StringSourceCodeModule(cellText, cellC(5)), 1);
        var location = LocationUtils.createTextInterval(from, to);
        return new OpenLErrorMessage(new OpenLCompilationException("Error", null, location, rule));
    }

    /** A table of column C, holding the given texts from C5 down. */
    private TableSyntaxNode tableHolding(String... texts) {
        var grid = mock(IGrid.class);
        for (var i = 0; i < texts.length; i++) {
            var cell = mock(ICell.class);
            when(cell.getStringValue()).thenReturn(texts[i]);
            when(grid.getCell(2, 4 + i)).thenReturn(cell);
        }
        var gridTable = mock(IGridTable.class);
        when(gridTable.getGrid()).thenReturn(grid);
        var node = mock(TableSyntaxNode.class);
        when(node.getId()).thenReturn("n1");
        when(node.getGridTable()).thenReturn(gridTable);
        when(node.getUriParser())
                .thenReturn(new XlsUrlParser("file:/wb.xlsx?sheet=Sheet1&range=C5:C" + (4 + texts.length)));
        when(model.getAllTableSyntaxNodes()).thenReturn(Set.of(node));
        return node;
    }

    @Test
    void aMessageNamesThePieceOfTheCellItIsAbout() {
        tableHolding("=BlaBla+100");

        var result = mapper.mapSorted(List.of(errorAbout("=BlaBla+100", 0, 5)), model);

        // The screen draws the cell, so only where the piece begins and ends crosses the wire — counted in the
        // cell's own text, which the '=' of a spreadsheet step begins one character before the rule.
        var location = assertInstanceOf(TableMessageSource.class, result.getFirst().location());
        assertEquals(1, location.start());
        assertEquals(7, location.end());
    }

    @Test
    void aMessageAboutAWholeRuleMarksAllOfItInTheCell() {
        tableHolding("=BlaBla+100");
        var rule = new SubTextSourceCodeModule(new StringSourceCodeModule("=BlaBla+100", cellC(5)), 1);
        var error = new OpenLCompilationException("Error", null, null, rule);

        var result = mapper.mapSorted(List.of(new OpenLErrorMessage(error)), model);

        var location = (TableMessageSource) result.getFirst().location();
        assertEquals(1, location.start());
        assertEquals(11, location.end());
    }

    @Test
    void aWarningNamesThePieceOfTheCellItWasRaisedAbout() {
        tableHolding("Bonus > limit");
        var node = mock(ISyntaxNode.class);
        when(node.getModule()).thenReturn(new StringSourceCodeModule("Bonus > limit", cellC(5)));
        when(node.getSourceLocation()).thenReturn(LocationUtils.createTextInterval(0, 4));
        var warning = new OpenLWarnMessage("deprecated", node);

        var result = mapper.mapSorted(List.of(warning), model);

        var location = (TableMessageSource) result.getFirst().location();
        assertEquals(0, location.start());
        assertEquals(5, location.end());
    }

    @Test
    void listsTheErrorsFirstAndTheInformationMessagesLast() {
        tableHolding("premium");
        var name = mock(ISyntaxNode.class);
        when(name.getModule()).thenReturn(new StringSourceCodeModule("premium", cellC(5)));
        // Raised first, so a list in the order of the ids would tell it first
        var info = new OpenLLintMessage("Field 'premium' of datatype 'Policy' is not used in the current project.",
                Severity.INFO,
                name,
                null);
        var warning = new OpenLMessage("Deprecated", Severity.WARN);
        var error = new OpenLErrorMessage(new OpenLCompilationException("Error"));

        var result = mapper.mapSorted(List.of(info, warning, error), model);

        assertEquals(List.of(error.getId(), warning.getId(), info.getId()),
                result.stream().map(message -> message.source().id()).toList());
    }

    @Test
    void aMessageTheCellNoLongerSpellsOutMarksNothing() {
        tableHolding("=Something else");

        var result = mapper.mapSorted(List.of(errorAbout("=BlaBla+100", 0, 5)), model);

        var location = (TableMessageSource) result.getFirst().location();
        assertNull(location.start(), "a rule that is not what the cell says has nothing to mark in it");
    }

    @Test
    void aMessageInAMethodBodyMarksThePieceInTheCellThatHoldsIt() {
        tableHolding("int a = 1;\nint b = 2;", "return format(a);");
        var body = new CompositeSourceCodeModule(new IOpenSourceCodeModule[]{
                new StringSourceCodeModule("int a = 1;\nint b = 2;", cellC(5)),
                new StringSourceCodeModule("return format(a);", cellC(6))}, "\n");
        // "format(a)" on the third line of the body, which is the first line of the second cell.
        var error = new OpenLCompilationException("Error", null, LocationUtils.createTextInterval(29, 37), body);

        var result = mapper.mapSorted(List.of(new OpenLErrorMessage(error)), model);

        var location = (TableMessageSource) result.getFirst().location();
        assertEquals("C6", location.cell());
        assertEquals(7, location.start());
        assertEquals(16, location.end());
    }

    @Test
    void aMessageAboutABlankCellMarksNothing() {
        tableHolding("   ");
        var error = new OpenLCompilationException("Error", null, null, new StringSourceCodeModule("   ", cellC(5)));

        var result = mapper.mapSorted(List.of(new OpenLErrorMessage(error)), model);

        var location = (TableMessageSource) result.getFirst().location();
        assertNull(location.start());
        assertNull(location.end());
    }

    @Test
    void aMessageAboutTheTableItselfMarksNothing() {
        var node = tableHolding("=BlaBla+100");
        when(node.getUriParser()).thenReturn(new XlsUrlParser("file:/wb.xlsx?sheet=Sheet1&range=C5:D6"));

        var result = mapper.mapSorted(List.of(message("file:/wb.xlsx?sheet=Sheet1&range=C5:D6")), model);

        var location = (TableMessageSource) result.getFirst().location();
        assertNull(location.start());
        assertNull(location.end());
    }

    @Test
    void indexesTablesAndModulesOncePerCallNotPerMessage() {
        mapper.mapSorted(List.of(message("u1"), message("u2"), message("u3")), model);

        // The whole point of the fix: index the model once, not rescan it for every message.
        verify(model, times(1)).getAllTableSyntaxNodes();
        verify(model, times(1)).getWebStudioWorkspaceDependencyManager();
    }

    @Test
    void resolvesAMessageToItsOwningModule() {
        var dependencyManager = workspaceOf(module("Rating", "uri"));
        when(model.getWebStudioWorkspaceDependencyManager()).thenReturn(dependencyManager);

        var result = mapper.mapSorted(List.of(message("uri")), model);

        assertEquals(1, result.size());
        var location = assertInstanceOf(ModuleMessageSource.class, result.getFirst().location());
        assertEquals("Rating", location.name());
    }

    @Test
    void skipsProjectLoadersWhenResolvingTheModule() {
        var projectLoader = mock(IDependencyLoader.class);
        when(projectLoader.isProjectLoader()).thenReturn(true);
        var dependencyManager = mock(WebStudioWorkspaceRelatedDependencyManager.class);
        when(dependencyManager.getDependencyLoaders()).thenReturn(List.of(projectLoader));
        when(model.getWebStudioWorkspaceDependencyManager()).thenReturn(dependencyManager);

        var result = mapper.mapSorted(List.of(message("uri")), model);

        assertNull(result.getFirst().location());
        verify(projectLoader, times(0)).getModule();
    }

    @Test
    void resolvesAMessageToTheTableItIntersects() {
        var node = mock(TableSyntaxNode.class);
        when(node.getId()).thenReturn("n1");
        when(node.getUriParser()).thenReturn(new XlsUrlParser("file:/wb.xlsx?sheet=Sheet1&range=A1:C3"));
        when(model.getAllTableSyntaxNodes()).thenReturn(Set.of(node));

        var result = mapper.mapSorted(List.of(message("file:/wb.xlsx?sheet=Sheet1&range=A1:B2")), model);

        var location = assertInstanceOf(TableMessageSource.class, result.getFirst().location());
        assertEquals("n1", location.id());
        assertEquals("A1", location.cell());
    }

    @Test
    void ignoresTablesOnOtherSheetsWhenLocating() {
        var otherSheet = mock(TableSyntaxNode.class);
        when(otherSheet.getUriParser()).thenReturn(new XlsUrlParser("file:/wb.xlsx?sheet=Other&range=A1:C3"));
        when(model.getAllTableSyntaxNodes()).thenReturn(Set.of(otherSheet));

        var result = mapper.mapSorted(List.of(message("file:/wb.xlsx?sheet=Sheet1&range=A1:B2")), model);

        assertNull(result.getFirst().location());
    }

    @Test
    void hasNoLocationWhenNothingMatches() {
        var result = mapper.mapSorted(List.of(message("uri")), model);

        assertEquals(1, result.size());
        assertNull(result.getFirst().location());
    }

    @Test
    void hasNoLocationForAMessageWithoutSourceLocation() {
        var result = mapper.mapSorted(List.of(message(null)), model);

        assertEquals(1, result.size());
        assertNull(result.getFirst().location());
    }

    /** A module of a project of the design repository, the workspace addressing that project. */
    private static Module moduleOfProject(WebStudio studio, String projectName, String moduleName, String uri) {
        var descriptor = new ProjectDescriptor();
        descriptor.setName(projectName);
        descriptor.setProjectFolder(Path.of("/workspace/design", projectName));
        var module = module(moduleName, uri);
        when(module.getProject()).thenReturn(descriptor);
        var project = mock(RulesProject.class);
        when(project.getProjectId()).thenReturn(ProjectIds.of("design", projectName));
        when(studio.projectOf("design", descriptor)).thenReturn(project);
        return module;
    }

    /** A workspace that compiled the first module, opened, and the others its project depends on. */
    private void compiled(WebStudio studio, Module opened, Module... dependencies) {
        var all = new ArrayList<Module>(List.of(dependencies));
        all.addFirst(opened);
        var projects = all.stream().map(Module::getProject).toList();
        var workspace = workspaceOf(all.toArray(Module[]::new));
        when(studio.getProjects()).thenReturn(Map.of("design", projects));
        when(model.getStudio()).thenReturn(studio);
        when(model.getModuleInfo()).thenReturn(opened);
        when(model.getWebStudioWorkspaceDependencyManager()).thenReturn(workspace);
    }

    @Test
    void aMessageRaisedInTheProjectBeingCompiledNamesNoProject() {
        var studio = mock(WebStudio.class);
        compiled(studio, moduleOfProject(studio, "Rating", "Main", "uri"),
                moduleOfProject(studio, "Shared Rules", "Shared", "shared"));

        var result = mapper.mapSorted(List.of(message("uri")), model);

        // The reader knows which project it asked about
        var location = (ModuleMessageSource) result.getFirst().location();
        assertEquals("Main", location.name());
        assertNull(location.project());
        assertNull(location.projectId());
    }

    @Test
    void aMessageRaisedInADependencyNamesThatProjectAndNotTheOneBeingCompiled() {
        var studio = mock(WebStudio.class);
        compiled(studio, moduleOfProject(studio, "Rating", "Main", "main"),
                moduleOfProject(studio, "Shared Rules", "Shared", "uri"));

        var result = mapper.mapSorted(List.of(message("uri")), model);

        // The reader is sent to the project the message was raised in, which a dependency is.
        var location = (ModuleMessageSource) result.getFirst().location();
        assertEquals("Shared", location.name());
        assertEquals("Shared Rules", location.project());
        assertEquals(ProjectIds.of("design", "Shared Rules").value(), location.projectId());
    }

    @Test
    void aMessageRaisedInAProjectDownloadedFromMavenNamesItsMavenId() {
        var downloaded = new ProjectDescriptor();
        downloaded.setName("Domain");
        downloaded.setProjectFolder(Path.of("/maven/com/example/domain/1.0.0/domain-1.0.0-1"));
        var module = module("Domain", "uri");
        when(module.getProject()).thenReturn(downloaded);
        var workspace = workspaceOf(module);
        when(model.getWebStudioWorkspaceDependencyManager()).thenReturn(workspace);
        var studio = mock(WebStudio.class);
        var resolver = mock(MavenDependencyResolver.class);
        when(studio.getProjects()).thenReturn(Map.of());
        when(studio.getMavenDependencyResolver()).thenReturn(resolver);
        when(resolver.coordinatesOf(downloaded.getProjectFolder()))
                .thenReturn(new MavenCoordinates("com.example", "domain", "1.0.0"));
        when(model.getStudio()).thenReturn(studio);

        var result = mapper.mapSorted(List.of(message("uri")), model);

        // A downloaded project is addressed by the id it is opened under in the session
        var location = (ModuleMessageSource) result.getFirst().location();
        assertEquals("Domain", location.project());
        assertEquals("maven:com.example:domain:1.0.0", location.projectId());
    }

    @Test
    void aProjectTheSessionCannotNameLeavesTheMessageWhereItIs() {
        var workspace = workspaceOf(module("Rating", "uri"));
        when(model.getWebStudioWorkspaceDependencyManager()).thenReturn(workspace);

        var result = mapper.mapSorted(List.of(message("uri")), model);

        var location = (ModuleMessageSource) result.getFirst().location();
        assertEquals("Rating", location.name());
        assertNull(location.projectId(), "a message names no project when the session cannot address one");
    }

    @Test
    void aLocalizationMessageNamesItsFileFromTheProjectFolderAndThePiecesOfItsTextOrItsPlacesInTheFile() {
        var folder = Path.of("projects", "Rating").toAbsolutePath();
        var file = folder.resolve("i18n/message_zh_TW.properties");
        var uri = file.toUri().toString();
        var text = "總計{0，number，0.##}";
        var message = new OpenLFileMessage("Full-width", file, 3, "total", "zh_TW",
                List.of(new SourceRange(uri, text, 4, 5), new SourceRange(uri, text, 11, 12)),
                List.of(new TextRange(3, 12, 3, 13), new TextRange(3, 19, 3, 20)));

        var inText = (LocalizationFileMessageSource) mapper
                .mapFileMessages(List.of(message), folder, MessagePositions.TEXT)
                .getFirst()
                .location();
        var inFile = (LocalizationFileMessageSource) mapper
                .mapFileMessages(List.of(message), folder, MessagePositions.FILE)
                .getFirst()
                .location();

        assertEquals("i18n/message_zh_TW.properties", inText.path());
        assertEquals(3, inText.line());
        assertEquals("total", inText.key());
        assertEquals("zh_TW", inText.language());
        // One way at a time: the pieces of the text for a screen of the texts, the places of the file for its editor.
        assertEquals(List.of(new TextSpot(4, 5), new TextSpot(11, 12)), inText.spots());
        assertNull(inText.places());
        assertEquals(List.of(new FilePlace(3, 12, 3, 13), new FilePlace(3, 19, 3, 20)), inFile.places());
        assertNull(inFile.spots());
    }

    @Test
    void aMessageAboutAWholeFileNamesNoKeyAndNoPieces() {
        var folder = Path.of("projects", "Rating").toAbsolutePath();
        var message = new OpenLFileMessage("Untranslated", folder.resolve("i18n/message_fr.properties"), 1, null,
                "fr");

        var location = (LocalizationFileMessageSource) mapper.mapFileMessages(List.of(message), folder,
                        MessagePositions.FILE)
                .getFirst()
                .location();

        assertNull(location.key());
        assertNull(location.spots());
        assertNull(location.places());
        assertEquals("fr", location.language());
    }

    @Test
    void aFileOutsideTheProjectFolderIsNamedByItsAddress() {
        var file = Path.of("elsewhere", "i18n", "message.properties").toAbsolutePath();
        var message = new OpenLFileMessage("Written twice", file, 2, "greeting", "");

        var location = (LocalizationFileMessageSource) mapper
                .mapFileMessages(List.of(message),
                        Path.of("projects", "Rating").toAbsolutePath(),
                        MessagePositions.FILE)
                .getFirst()
                .location();

        assertEquals(file.toUri().toString(), location.path());
    }

    @Test
    void messagesAboutFilesAreMappedWithoutIndexingTheTables() {
        var message = new OpenLFileMessage("Written twice", Path.of("i18n", "message.properties"), 2, "greeting", "");

        var result = mapper.mapSorted(List.of(message), model);

        // The compilation status tells the places of the file.
        var location = assertInstanceOf(LocalizationFileMessageSource.class, result.getFirst().location());
        assertNull(location.spots());
        // A running compilation holds the model, so a message that names a file must not read it.
        verify(model, never()).getAllTableSyntaxNodes();
        verify(model, never()).getWebStudioWorkspaceDependencyManager();
    }
}
