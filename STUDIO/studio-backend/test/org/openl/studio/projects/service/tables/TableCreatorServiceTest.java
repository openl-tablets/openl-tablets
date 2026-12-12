package org.openl.studio.projects.service.tables;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.excel.parser.markdown.MarkdownWriteException;
import org.openl.rules.common.ProjectException;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.syntax.WorkbookSyntaxNode;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.ui.ProjectModel;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.model.files.FileNode;
import org.openl.studio.projects.model.tables.CreateNewTableRequest;
import org.openl.studio.projects.model.tables.RawTableCell;
import org.openl.studio.projects.model.tables.RawTableRegion;
import org.openl.studio.projects.model.tables.RawTableRole;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.model.tables.TableKind;
import org.openl.studio.projects.service.files.FileCriteriaQuery;
import org.openl.studio.projects.service.files.FileRoot;
import org.openl.studio.projects.service.files.FileViewMode;
import org.openl.studio.projects.service.files.ProjectFileRootFactory;
import org.openl.studio.projects.service.files.ProjectFilesService;
import org.openl.studio.projects.service.tables.write.TableWriterExecutor;
import org.openl.studio.projects.service.tables.write.TableWritersFactory;

class TableCreatorServiceTest {

    private final TableWritersFactory tableWritersFactory = mock(TableWritersFactory.class);
    private final TableWriterExecutor tableWriterExecutor = mock(TableWriterExecutor.class);
    private final ProjectFilesService projectFilesService = mock(ProjectFilesService.class);
    private final ProjectFileRootFactory projectFileRootFactory = mock(ProjectFileRootFactory.class);
    private final SystemPropertiesService systemPropertiesService = mock(SystemPropertiesService.class);
    private final RulesProject project = mock(RulesProject.class);
    private final FileRoot root = mock(FileRoot.class);
    private final MarkdownTableFiles markdownTableFiles = new MarkdownTableFiles(projectFilesService,
            projectFileRootFactory);
    private final Map<String, byte[]> createdResources = new LinkedHashMap<>();
    private final Map<String, byte[]> updatedResources = new LinkedHashMap<>();

    private TableCreatorService service;

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() {
        service = new TableCreatorService(
                tableWritersFactory,
                tableWriterExecutor,
                projectFilesService,
                projectFileRootFactory,
                systemPropertiesService, mock(TableFormatting.class), markdownTableFiles);
        when(systemPropertiesService.onCreate()).thenReturn(Map.of());
        when(projectFileRootFactory.of(project)).thenReturn(root);
        when(project.getBusinessName()).thenReturn("Example");
        doAnswer(invocation -> {
            var path = invocation.getArgument(1, String.class);
            try (var content = invocation.getArgument(2, InputStream.class)) {
                createdResources.put(path, content.readAllBytes());
            }
            return null;
        }).when(projectFilesService).createResource(any(), anyString(), any(), anyBoolean());
        doAnswer(invocation -> {
            var path = invocation.getArgument(1, String.class);
            try (var content = invocation.getArgument(2, InputStream.class)) {
                updatedResources.put(path, content.readAllBytes());
            }
            return null;
        }).when(projectFilesService).updateResource(any(), anyString(), any());
    }

    @Test
    void refusesASheetOfAModuleThatDidNotCompile() {
        var model = mock(ProjectModel.class);

        var error = assertThrows(NullPointerException.class, () -> service.sheetGridModel(model, "Sheet1"));

        assertEquals("The module is not compiled", error.getMessage());
    }

    @Test
    void writesASheetNamedPastTheLengthExcelKeepsWhereItsShortenedNameIs() throws Exception {
        var written = TableTestProjects.writeProject(dir.resolve("long"), "long", "Rules",
                new String[][]{{"Datatype Plan"}, {"String", "name"}});
        var model = TableTestProjects.projectModel(written);
        var longName = "CalculatePremiumForCommercialAutoPolicy";

        var first = service.sheetGridModel(model, longName);
        var again = service.sheetGridModel(model, longName);
        var sharingTheShortName = service.sheetGridModel(model, longName + "V2");

        // Excel keeps the first 31 characters of a sheet name, so every one of them is the sheet of that name
        var sheet = first.getSheetSource().getSheet();
        assertEquals(longName.substring(0, 31), sheet.getSheetName());
        assertEquals(sheet, again.getSheetSource().getSheet());
        assertEquals(sheet, sharingTheShortName.getSheetSource().getSheet());
    }

    @Test
    void refusesToWriteATableIntoAMarkdownModule() {
        var model = mock(ProjectModel.class);
        var moduleNode = mock(XlsModuleSyntaxNode.class);
        var workbookNode = mock(WorkbookSyntaxNode.class);
        // The first workbook of the module may be an Excel file it includes: the module itself decides
        var included = mock(XlsWorkbookSourceCodeModule.class);
        when(model.getXlsModuleNode()).thenReturn(moduleNode);
        when(moduleNode.getWorkbookSyntaxNodes()).thenReturn(new WorkbookSyntaxNode[]{workbookNode});
        when(workbookNode.getWorkbookSourceCodeModule()).thenReturn(included);
        when(included.getUri()).thenReturn("file:/projects/Example/rules/Rates.xlsx");
        var module = new Module();
        module.setName("Rating");
        module.setRulesRootPath("rules/Rating.md");
        when(model.getModuleInfo()).thenReturn(module);

        var error = assertThrows(BadRequestException.class, () -> service.sheetGridModel(model, "Sheet1"));

        // A module of one Markdown file holds its one table, and is never a sheet POI writes on.
        assertEquals("openl.error.400.table.markdown.destination.message", error.getErrorCode());
        assertArrayEquals(new Object[]{"Rating"}, error.getArgs());
        verify(included, never()).getWorkbook();
    }

    @Test
    void createsDescriptorForSimpleProjectAndPreservesRootModule() throws Exception {
        var request = request("rules/Greeting.xlsx", rawTable(mergedHeader()));

        createModuleWithTable(simpleDescriptor(), request);

        assertEquals(List.of("rules/Greeting.xlsx", ProjectDescriptor.FILE_NAME),
                createdResources.keySet().stream().toList());
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(
                createdResources.get(ProjectDescriptor.FILE_NAME)));
        assertEquals(List.of("Main.xlsx", "rules/Greeting.xlsx"),
                descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            assertEquals("Rules Boolean Greeting()", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("Condition", sheet.getRow(2).getCell(1).getStringCellValue());
            assertEquals(1, sheet.getNumMergedRegions());
        }
    }

    @Test
    void registersModuleOutsideDefaultWildcards() throws Exception {
        var request = request("custom/Greeting.xlsx", rawTable(mergedHeader()));

        createModuleWithTable(simpleDescriptor(), request);

        assertEquals(List.of("custom/Greeting.xlsx", ProjectDescriptor.FILE_NAME),
                createdResources.keySet().stream().toList());
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(
                createdResources.get(ProjectDescriptor.FILE_NAME)));
        var module = descriptor.getModules().getLast();
        assertEquals("Greeting", module.getName());
        assertEquals("custom/Greeting.xlsx", module.getRulesRootPath());
        assertEquals(List.of("Main.xlsx", "custom/Greeting.xlsx"),
                descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
    }

    @Test
    void updatesExistingDescriptorAndPreservesCellValueTypes() throws Exception {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("Example");
        when(project.hasArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(true);
        var descriptorResource = mock(AProjectResource.class);
        when(descriptorResource.getContent()).thenReturn(new ByteArrayInputStream(descriptor.toBytes()));
        when(projectFilesService.getResource(root, ProjectDescriptor.FILE_NAME, null)).thenReturn(descriptorResource);
        var source = List.of(
                List.of(cell("Rules Boolean Greeting()", 2), RawTableCell.COVERED_CELL),
                List.of(cell(true), cell(42)),
                List.of(cell(new Date(0)), RawTableCell.builder().build()),
                List.of(cell(List.of("C:\\", "ACME, Inc")), cell("Result")));

        createModuleWithTable(simpleDescriptor(), request("custom/Greeting.xlsx", rawTable(source)));

        assertEquals(List.of(ProjectDescriptor.FILE_NAME), updatedResources.keySet().stream().toList());
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(
                createdResources.get("custom/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            assertTrue(sheet.getRow(2).getCell(1).getBooleanCellValue());
            assertEquals(42, sheet.getRow(2).getCell(2).getNumericCellValue());
            // Excel stores a date as a number, and OpenL reads it back as a date only while it is formatted as one.
            assertEquals(0, sheet.getRow(3).getCell(1).getDateCellValue().getTime());
            assertTrue(DateUtil.isCellDateFormatted(sheet.getRow(3).getCell(1)));
            assertEquals("C:\\ ,ACME\\, Inc", sheet.getRow(4).getCell(1).getStringCellValue());
        }
    }

    @Test
    void writesAnOpenLFormulaAsTextAndAnExcelFormulaAsAFormula() throws Exception {
        var source = List.of(
                List.of(cell("Spreadsheet SpreadsheetResult Calc()", 2), RawTableCell.COVERED_CELL),
                List.of(cell("Step"), cell("Value")),
                List.of(cell("F1"), cell("= product($F1:$F4)")),
                List.of(cell("F2"), RawTableCell.builder().value(0).formula("=2*3").build()),
                // A formula refers to a cell written after it: C7 holds 7.
                List.of(cell("F3"), RawTableCell.builder().formula("=C7*2").build()),
                List.of(cell("F4"), cell(7)));

        createModuleWithTable(simpleDescriptor(), request("custom/Greeting.xlsx", rawTable(source)));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(
                createdResources.get("custom/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            var openL = sheet.getRow(3).getCell(2);
            assertEquals(CellType.STRING, openL.getCellType());
            assertEquals("= product($F1:$F4)", openL.getStringCellValue());
            assertTrue(openL.getCellStyle().getQuotePrefixed(), "Excel keeps the text a text when it is edited");
            var excel = sheet.getRow(4).getCell(2);
            assertEquals(CellType.FORMULA, excel.getCellType());
            assertEquals("2*3", excel.getCellFormula());
            assertFalse(excel.getCellStyle().getQuotePrefixed());
            assertEquals(6, excel.getNumericCellValue());
            assertEquals(14, sheet.getRow(5).getCell(2).getNumericCellValue(), "computed from the cell written after it");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"=SUM(1,", "=INFO(\"osversion\")", "2*3", "= "})
    void refusesAnExcelFormulaExcelCannotRead(String formula) {
        var source = List.of(
                List.of(cell("Spreadsheet SpreadsheetResult Calc()", 2), RawTableCell.COVERED_CELL),
                List.of(cell("F1"), RawTableCell.builder().formula(formula).build()));
        var request = request("rules/Greeting.xlsx", rawTable(source));
        var descriptor = simpleDescriptor();

        var refused = assertThrows(BadRequestException.class, () -> createModuleWithTable(descriptor, request));

        assertEquals("openl.error.400.table.cell.formula.invalid.message", refused.getErrorCode());
        verify(projectFilesService, never()).createResource(any(), anyString(), any(), anyBoolean());
    }

    @Test
    void rejectsMergeOutsideTableBounds() {
        var invalidHeader = List.of(
                List.of(cell("Rules Boolean Greeting()", 3), RawTableCell.COVERED_CELL),
                List.of(cell("Condition"), cell("Result")));
        var request = request("rules/Greeting.xlsx", rawTable(invalidHeader));

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
        verify(projectFilesService, never()).createResource(any(), anyString(), any(), anyBoolean());
    }

    @Test
    void rejectsOverlappingMergedCells() {
        var overlapping = List.of(
                List.of(cell("Rules Boolean Greeting()", 2), cell("Overlap", 2), RawTableCell.COVERED_CELL),
                List.of(cell("Condition"), cell("Result"), cell("Extra")));
        var request = request("rules/Greeting.xlsx", rawTable(overlapping));

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void rejectsOversizedMergeInsteadOfOverflowing() {
        var overflowing = List.of(
                List.of(RawTableCell.builder().value("Rules Boolean Greeting()").rowspan(Integer.MAX_VALUE).build()),
                List.of(cell("Condition")));
        var request = request("rules/Greeting.xlsx", rawTable(overflowing));

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void rejectsNamelessTableRatherThanFailingOnIt() {
        // The name is what the header declares; a table saved without one can never be found again by its creator.
        assertThrows(BadRequestException.class, () -> service.requireTableName(null));
        assertThrows(BadRequestException.class, () -> service.requireTableName("  "));
    }

    @Test
    void rejectsBlankRowTheExistingModulePathRejectsToo() {
        var withBlankRow = List.of(
                List.of(cell("Rules Boolean Greeting()")),
                List.<RawTableCell>of(),
                List.of(cell("Condition")));
        var request = request("rules/Greeting.xlsx", rawTable(withBlankRow));

        // OpenL reads a blank line as the end of the table, so everything below it would be lost.
        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void rejectsRowThatReachesTheSheetBlank() {
        var falselyCovered = List.of(
                List.of(cell("Rules Boolean Greeting()")),
                // A covered cell gets the row past the payload check, and the blank beside it puts a cell on the
                // sheet — but no merge above spans into the row, so it is written empty all the same.
                List.of(RawTableCell.COVERED_CELL, cell(null)),
                List.of(cell("Condition")));
        var request = request("rules/Greeting.xlsx", rawTable(falselyCovered));

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void rejectsColumnThatReachesTheSheetBlank() {
        var withBlankColumn = List.of(
                // Both rows carry a value, so neither is blank on its own — the middle column is blank in both.
                List.of(cell("Rules Boolean Greeting()"), cell(null), cell(null)),
                List.of(cell("Condition"), cell(null), cell("Result")));
        var request = request("rules/Greeting.xlsx", rawTable(withBlankColumn));

        // OpenL reads the table only as far as the blank column, so the cells beyond it would be lost.
        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void keepsTrailingBlankColumnTheTableSimplyDoesNotReach() throws Exception {
        var trailingBlank = List.of(
                List.of(cell("Rules Boolean Greeting()"), cell(null)),
                List.of(cell("Condition"), cell(null)));

        // A blank line at the edge leaves the table narrower than the payload declared, which loses nothing — the
        // same answer a write into an existing module gives.
        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(trailingBlank)));

        assertTrue(createdResources.containsKey("rules/Greeting.xlsx"));
    }

    @Test
    void keepsColumnCoveredByAMergeDeclaredToItsLeft() throws Exception {
        var merged = List.of(
                List.of(cell("Rules Boolean Greeting()", 2), RawTableCell.COVERED_CELL),
                // The second column carries nothing of its own, but the header really does span into it.
                List.of(cell("Condition"), cell(null)));

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(merged)));

        assertTrue(createdResources.containsKey("rules/Greeting.xlsx"));
    }

    @Test
    void keepsRowCoveredByAMergeDeclaredAbove() throws Exception {
        var merged = List.of(
                List.of(RawTableCell.builder().value("Rules Boolean Greeting()").rowspan(2).build()),
                List.of(RawTableCell.COVERED_CELL),
                List.of(cell("Condition")));

        // The row carries nothing of its own, but the header really does span into it.
        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(merged)));

        assertTrue(createdResources.containsKey("rules/Greeting.xlsx"));
    }

    @Test
    void rejectsSheetNameExcelCannotStore() {
        var request = new CreateNewTableRequest("Greeting", "Rates/2026", "rules/Greeting.xlsx",
                rawTable(mergedHeader()), null);

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void declaresWildcardCoveredModuleWhenItsNameDiffersFromTheFile() throws Exception {
        var request = new CreateNewTableRequest("Pricing", "Greeting", "rules/Greeting.xlsx",
                rawTable(mergedHeader()), null);

        // The wildcard already covers the path, but it would name the module after its workbook, so the module is
        // declared explicitly to keep the requested name.
        createModuleWithTable(wildcardDescriptor(), request);

        // Left auto-discovered, the module would be named after its workbook and the requested name would be lost.
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(
                createdResources.get(ProjectDescriptor.FILE_NAME)));
        assertTrue(descriptor.getModules().stream().anyMatch(module -> "Pricing".equals(module.getName())
                && "rules/Greeting.xlsx".equals(module.getRulesRootPath())));
    }

    @Test
    void removesWorkbookWhenDescriptorCannotBeRead() throws Exception {
        mockBrokenDescriptor();
        var request = request("custom/Greeting.xlsx", rawTable(mergedHeader()));

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));

        verify(projectFilesService).deleteResource(root, "custom/Greeting.xlsx");
    }

    @Test
    void preservesDescriptorErrorWhenWorkbookRollbackFails() throws Exception {
        mockBrokenDescriptor();
        doThrow(new IllegalStateException("rollback failed"))
                .when(projectFilesService)
                .deleteResource(root, "custom/Greeting.xlsx");
        var request = request("custom/Greeting.xlsx", rawTable(mergedHeader()));

        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class,
                () -> createModuleWithTable(descriptor, request));
    }

    @Test
    void createsAnEmptyModuleWithABlankSheet() throws Exception {
        service.createEmptyModule(project, simpleDescriptor(), "Greeting", "custom/Greeting.xlsx", "Sheet1");

        assertEquals(List.of("custom/Greeting.xlsx", ProjectDescriptor.FILE_NAME),
                createdResources.keySet().stream().toList());
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("custom/Greeting.xlsx")))) {
            assertNotNull(workbook.getSheet("Sheet1"), "the sheet the caller named exists");
            assertEquals(0, workbook.getSheet("Sheet1").getPhysicalNumberOfRows(), "the module starts empty");
        }
    }

    @Test
    void deleteModuleRemovesTheWorkbookOfADescriptorFreeProject() {
        // A project with no rules.xml has nothing to undeclare, so only the workbook is removed.
        service.deleteModule(project, "Greeting", "custom/Greeting.xlsx");

        verify(projectFilesService).deleteResource(root, "custom/Greeting.xlsx");
        verify(projectFilesService, never()).updateResource(any(), anyString(), any());
    }

    @Test
    void deleteModuleDropsTheDeclarationFromRulesXml() throws Exception {
        var declared = new ProjectDescriptor();
        declared.setName("Example");
        var module = new Module();
        module.setName("Greeting");
        module.setRulesRootPath("custom/Greeting.xlsx");
        declared.setModules(new ArrayList<>(List.of(module)));
        when(project.hasArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(true);
        var descriptorResource = mock(AProjectResource.class);
        when(descriptorResource.getContent()).thenReturn(new ByteArrayInputStream(declared.toBytes()));
        when(projectFilesService.getResource(root, ProjectDescriptor.FILE_NAME, null)).thenReturn(descriptorResource);

        service.deleteModule(project, "Greeting", "custom/Greeting.xlsx");

        verify(projectFilesService).deleteResource(root, "custom/Greeting.xlsx");
        var rewritten = ProjectDescriptor.read(new ByteArrayInputStream(
                updatedResources.get(ProjectDescriptor.FILE_NAME)));
        assertTrue(rewritten.getModules() == null || rewritten.getModules().isEmpty(),
                "the declaration of the removed module is dropped");
    }

    @Test
    void deleteModuleKeepsASameNamedModuleDeclaredAtADifferentPath() throws Exception {
        var declared = new ProjectDescriptor();
        declared.setName("Example");
        var module = new Module();
        module.setName("Greeting");
        module.setRulesRootPath("rules/Greeting.xlsx");
        declared.setModules(new ArrayList<>(List.of(module)));
        when(project.hasArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(true);
        var descriptorResource = mock(AProjectResource.class);
        when(descriptorResource.getContent()).thenReturn(new ByteArrayInputStream(declared.toBytes()));
        when(projectFilesService.getResource(root, ProjectDescriptor.FILE_NAME, null)).thenReturn(descriptorResource);

        // Roll back a module of the same name but a different path: the declared one is matched by path and left alone.
        service.deleteModule(project, "Greeting", "custom/Greeting.xlsx");

        verify(projectFilesService).deleteResource(root, "custom/Greeting.xlsx");
        verify(projectFilesService, never()).updateResource(any(), anyString(), any());
    }

    @Test
    void stampsTheTableItWritesIntoANewModuleAsCreated() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(mergedHeader())));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            assertEquals("Rules Boolean Greeting()", sheet.getRow(1).getCell(1).getStringCellValue());
            // The properties section stands between the header and the body, the way OpenL reads it.
            assertEquals("properties", sheet.getRow(2).getCell(1).getStringCellValue());
            assertEquals("createdBy", sheet.getRow(2).getCell(2).getStringCellValue());
            assertEquals("jane", sheet.getRow(2).getCell(3).getStringCellValue());
            assertEquals("createdOn", sheet.getRow(3).getCell(2).getStringCellValue());
            assertEquals("Condition", sheet.getRow(4).getCell(1).getStringCellValue());
            // The header spans the widened table, and the marker spans both property rows.
            assertEquals(List.of("B2:D2", "B3:B4"),
                    sheet.getMergedRegions().stream().map(CellRangeAddress::formatAsString).sorted().toList());
        }
    }

    @Test
    void formatsATableWrittenIntoANewModuleInTheRegionsItsBuilderSent() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());
        var formatting = mock(TableFormatting.class);
        when(formatting.onSave()).thenReturn(true);
        var formatted = new TableCreatorService(tableWritersFactory, tableWriterExecutor, projectFilesService,
                projectFileRootFactory, systemPropertiesService, formatting, markdownTableFiles);
        var regions = List.of(
                new RawTableRegion(RawTableRole.SIGNATURE, null, 0, 0, 0, 1),
                new RawTableRegion(RawTableRole.INPUT_TITLE, null, 1, 0, 1, 0),
                new RawTableRegion(RawTableRole.OUTPUT_TITLE, null, 1, 1, 1, 1),
                new RawTableRegion(RawTableRole.VALUE, null, 2, 0, 2, 0),
                new RawTableRegion(RawTableRole.OUTPUT, null, 2, 1, 2, 1),
                // Past the table as sent: left out.
                new RawTableRegion(RawTableRole.OUTPUT, null, 3, 0, 3, 1));
        var request = new CreateNewTableRequest("Greeting", "Greeting", "rules/Greeting.xlsx",
                rawTable(mergedHeader()), regions);

        formatted.createModuleWithTable(project, simpleDescriptor(), request, (RawTableView) request.table());

        var module = dir.resolve("format-on-create.xlsx");
        Files.write(module, createdResources.get("rules/Greeting.xlsx"));
        // The properties OpenL Studio stamped under the header move the body down by two rows.
        assertEquals("Title", TableTestProjects.styleNameAt(module, "Greeting", 1, 1));
        assertEquals("Explanatory Text", TableTestProjects.styleNameAt(module, "Greeting", 2, 3));
        assertEquals("Heading 3", TableTestProjects.styleNameAt(module, "Greeting", 4, 1));
        assertEquals("Heading 2", TableTestProjects.styleNameAt(module, "Greeting", 4, 2));
        assertEquals("Input", TableTestProjects.styleNameAt(module, "Greeting", 5, 1));
        assertEquals("Output", TableTestProjects.styleNameAt(module, "Greeting", 5, 2));
        assertEquals("Output", TableTestProjects.styleNameAt(module, "Greeting", 5, 3), "The widened column");
    }

    @Test
    void formatsATableSentWithNoRegionsInTheRolesItsTextTells() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());
        var formatting = mock(TableFormatting.class);
        when(formatting.onSave()).thenReturn(true);
        var formatted = new TableCreatorService(tableWritersFactory, tableWriterExecutor, projectFilesService,
                projectFileRootFactory, systemPropertiesService, formatting, markdownTableFiles);
        var smartRules = RawTableView.builder()
                .kind(TableKind.RULES)
                .name("Greeting")
                .source(List.of(
                        List.of(cell("SmartRules String Greeting(Integer hour)")),
                        List.of(cell("Hour"), cell("Greeting")),
                        List.of(cell("< 12"), cell("Good Morning"))))
                .build();
        var request = request("rules/Greeting.xlsx", smartRules);

        formatted.createModuleWithTable(project, simpleDescriptor(), request, (RawTableView) request.table());

        var module = dir.resolve("format-on-create-text.xlsx");
        Files.write(module, createdResources.get("rules/Greeting.xlsx"));
        // The properties OpenL Studio stamped under the header move the body down by two rows.
        assertEquals("Title", TableTestProjects.styleNameAt(module, "Greeting", 1, 1));
        assertEquals("Explanatory Text", TableTestProjects.styleNameAt(module, "Greeting", 2, 3));
        assertEquals("Heading 3", TableTestProjects.styleNameAt(module, "Greeting", 4, 1));
        assertEquals("Heading 2", TableTestProjects.styleNameAt(module, "Greeting", 4, 2));
        assertEquals("Input", TableTestProjects.styleNameAt(module, "Greeting", 5, 1));
        assertEquals("Output", TableTestProjects.styleNameAt(module, "Greeting", 5, 2));
    }

    @Test
    void writesATableAsSentWhileTablesAreNotFormattedOnSave() throws Exception {
        var regions = List.of(new RawTableRegion(RawTableRole.SIGNATURE, null, 0, 0, 0, 1));
        var request = new CreateNewTableRequest("Greeting", "Greeting", "rules/Greeting.xlsx",
                rawTable(mergedHeader()), regions);

        createModuleWithTable(simpleDescriptor(), request);

        var module = dir.resolve("format-on-create-off.xlsx");
        Files.write(module, createdResources.get("rules/Greeting.xlsx"));
        assertNull(TableTestProjects.styleNameAt(module, "Greeting", 1, 1));
    }

    @Test
    void stampsTheCreationDateAsADateTheEngineReadsBack() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(mergedHeader())));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            var createdOn = workbook.getSheet("Greeting").getRow(3).getCell(3);
            assertEquals(0, createdOn.getDateCellValue().getTime());
            assertTrue(DateUtil.isCellDateFormatted(createdOn));
        }
    }

    @Test
    void stampsAWideTableWithItsValuesReachingTheRightEdge() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());
        var wide = List.of(
                List.of(cell("Rules Boolean Greeting()", 4), RawTableCell.COVERED_CELL, RawTableCell.COVERED_CELL,
                        RawTableCell.COVERED_CELL),
                List.of(cell("C1"), cell("C2"), cell("C3"), cell("RET1")),
                List.of(cell("true"), cell("true"), cell("true"), cell("true")));

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(wide)));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            // The value spans the columns beside it, which would otherwise read as cells of the section.
            assertEquals(List.of("B2:E2", "B3:B4", "D3:E3", "D4:E4"),
                    sheet.getMergedRegions().stream().map(CellRangeAddress::formatAsString).sorted().toList());
        }
    }

    @Test
    void leavesATableThatCarriesItsOwnPropertiesUnstamped() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());
        var declaring = List.of(
                List.of(cell("Rules Boolean Greeting()", 3), RawTableCell.COVERED_CELL, RawTableCell.COVERED_CELL),
                List.of(cell("properties"), cell("category"), cell("Auto")),
                List.of(cell("Condition"), cell("Result"), cell("Extra")));

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", rawTable(declaring)));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            // OpenL reads the first properties section alone, so a second one would leave these rows in the body.
            assertEquals("category", sheet.getRow(2).getCell(2).getStringCellValue());
            assertEquals("Condition", sheet.getRow(3).getCell(1).getStringCellValue());
        }
    }

    @Test
    void leavesATableOpenLReadsNoPropertiesOnUnstamped() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());
        var environment = RawTableView.builder()
                .kind(TableKind.ENVIRONMENT)
                .name("Env")
                .source(List.of(List.of(cell("Environment"), RawTableCell.COVERED_CELL),
                        List.of(cell("import"), cell("org.openl"))))
                .build();

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", environment));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            // An Environment table reads no row as a property, so a stamped one would not compile.
            assertEquals("import", workbook.getSheet("Greeting").getRow(2).getCell(1).getStringCellValue());
        }
    }

    @Test
    void leavesAFreeFormTableUnstamped() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(stamp());
        var freeForm = RawTableView.builder()
                .kind(TableKind.OTHER)
                .name("Notes")
                .source(List.of(List.of(cell("Notes")), List.of(cell("anything"))))
                .build();

        createModuleWithTable(simpleDescriptor(), request("rules/Greeting.xlsx", freeForm));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(createdResources.get("rules/Greeting.xlsx")))) {
            var sheet = workbook.getSheet("Greeting");
            // OpenL reads none of a free-form table's rows as properties, so nothing is written between them.
            assertEquals("anything", sheet.getRow(2).getCell(1).getStringCellValue());
        }
    }

    @Test
    void writesATableOfAMarkdownModuleIntoAFileOfItsOwn() throws Exception {
        when(systemPropertiesService.onCreate()).thenReturn(Map.of("createdBy", "jane"));
        var request = new CreateNewTableRequest("Greetings", null, null, premium(), null);

        var id = markdownCreator().createTable(request, markdownModule());

        assertEquals(List.of("rules/Greetings/Premium.md"), createdResources.keySet().stream().toList());
        // The properties the table is stamped with go into the front matter, the rows of the body into the table
        assertEquals("""
                ---
                table: SmartRules String Premium(Integer age)
                properties:
                  createdBy: jane
                ---

                | Age | Premium |
                |---|---|
                | 0-17 | Low |
                | 18-120 | High |
                """, written("rules/Greetings/Premium.md"));
        // The editor opens the new table by the id the module compiles it under
        assertEquals(compiled("Premium").getId(), id);
    }

    @Test
    void writesATableOfAMarkdownModuleIntoTheFolderItsSheetNames() throws Exception {
        var request = new CreateNewTableRequest("Greetings", "rates", null, premium(), null);

        var id = markdownCreator().createTable(request, markdownModule());

        assertEquals(List.of("rules/Greetings/rates/Premium.md"), createdResources.keySet().stream().toList());
        written("rules/Greetings/rates/Premium.md");
        assertEquals(compiled("Premium").getId(), id);
    }

    @Test
    void createsAModuleOfMarkdownFilesForAPathThatIsNoWorkbook() throws Exception {
        var request = new CreateNewTableRequest("Greeting", "rates", "rules/Greetings", rawTable(mergedHeader()), null);

        createModuleWithTable(simpleDescriptor(), request);

        // The sheet is the folder of the file in the module
        assertEquals(List.of("rules/Greetings/rates/Greeting.md", ProjectDescriptor.FILE_NAME),
                createdResources.keySet().stream().toList());
        assertEquals("""
                ---
                table: Rules Boolean Greeting()
                ---

                | Condition | Result |
                |---|---|
                | true | true |
                """, new String(createdResources.get("rules/Greetings/rates/Greeting.md"), StandardCharsets.UTF_8));
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(
                createdResources.get(ProjectDescriptor.FILE_NAME)));
        assertEquals(List.of("Main.xlsx", "rules/Greetings"),
                descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
    }

    @Test
    void refusesAMarkdownModuleWhoseMergesReachPastTheTableOrOverlap() {
        var descriptor = simpleDescriptor();
        var overlapping = request("rules/Greetings", rawTable(List.of(
                List.of(cell("Rules Boolean Greeting()", 3), RawTableCell.COVERED_CELL, RawTableCell.COVERED_CELL),
                List.of(cell("Condition", 2), cell("Result", 2), RawTableCell.COVERED_CELL),
                List.of(cell("true"), cell("true"), cell("true")))));
        var oversized = request("rules/Greetings", rawTable(List.of(
                List.of(cell("Rules Boolean Greeting()", 2), RawTableCell.COVERED_CELL),
                List.of(RawTableCell.builder().value("Condition").rowspan(Integer.MAX_VALUE).build(), cell("Result")),
                List.of(RawTableCell.COVERED_CELL, cell("true")))));

        for (var request : List.of(overlapping, oversized)) {
            var error = assertThrows(BadRequestException.class, () -> createModuleWithTable(descriptor, request));
            assertEquals("openl.error.400.table.new-module.merge-range.message", error.getErrorCode());
        }
        verify(projectFilesService, never()).createResource(any(), anyString(), any(), anyBoolean());
    }

    @Test
    void refusesAMarkdownModuleWhoseTableHoldsAnExcelFormula() {
        var descriptor = simpleDescriptor();
        var request = request("rules/Greetings", rawTable(List.of(
                List.of(cell("Rules Boolean Greeting()", 2), RawTableCell.COVERED_CELL),
                List.of(cell("Condition"), cell("Result")),
                List.of(cell("true"), RawTableCell.builder().value(true).formula("=TRUE()").build()))));

        // A Markdown file holds no Excel formulas: a text starting with = is an OpenL formula
        var error = assertThrows(MarkdownWriteException.class, () -> createModuleWithTable(descriptor, request));

        assertEquals("""
                The Excel formula '=TRUE()' cannot be written in a Markdown table, which holds values and OpenL \
                formulas""", error.getMessage());
        verify(projectFilesService, never()).createResource(any(), anyString(), any(), anyBoolean());
    }

    @Test
    void writesANewModuleOfMarkdownFilesWithItsFirstTable() throws Exception {
        // The sheet of the module's own name is the module folder
        var grid = service.newMarkdownModule(project, simpleDescriptor(), "Greetings", "rules/Greetings/", "Greetings",
                "Greeting", TableKind.RULES);
        grid.setCellValue(0, 0, "Rules Boolean Greeting()");
        grid.setCellValue(0, 1, "Condition");
        grid.setCellValue(0, 2, "true");

        grid.save();

        assertEquals(List.of("rules/Greetings/Greeting.md", ProjectDescriptor.FILE_NAME),
                createdResources.keySet().stream().toList());
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(
                createdResources.get(ProjectDescriptor.FILE_NAME)));
        assertEquals(List.of("Main.xlsx", "rules/Greetings"),
                descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
    }

    @Test
    void removesTheFolderOfAMarkdownModuleTheDescriptorFailedToTake() throws Exception {
        mockBrokenDescriptor();
        var request = request("rules/Greetings", rawTable(mergedHeader()));
        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class, () -> createModuleWithTable(descriptor, request));

        verify(projectFilesService).deleteResource(root, "rules/Greetings");
    }

    /** A folder that held files before is no new folder: the failed registration takes back the file written alone. */
    @Test
    void keepsTheFilesOfAnExistingFolderTheDescriptorFailedToTakeAsAModule() throws Exception {
        mockBrokenDescriptor();
        var files = FileCriteriaQuery.builder().basePath("rules").build();
        when(projectFilesService.getResources(root, files, true, FileViewMode.FLAT, null))
                .thenReturn(List.of(FileNode.builder().path("rules/Main.xlsx").build()));
        // A sheet of its own name is a folder in the module folder: one named after the module is the folder itself
        var request = new CreateNewTableRequest("Greeting", "Rates", "rules", rawTable(mergedHeader()), null);
        var descriptor = simpleDescriptor();

        assertThrows(BadRequestException.class, () -> createModuleWithTable(descriptor, request));

        // The folder of the sheet is new: it goes with the file written into it
        verify(projectFilesService).deleteResource(root, "rules/Rates");
        verify(projectFilesService, never()).deleteResource(root, "rules");
    }

    private static Map<String, Object> stamp() {
        var stamped = new LinkedHashMap<String, Object>();
        stamped.put("createdBy", "jane");
        stamped.put("createdOn", new Date(0));
        return stamped;
    }

    private void createModuleWithTable(ProjectDescriptor descriptor,
                                       CreateNewTableRequest request) throws ProjectException {
        service.createModuleWithTable(project, descriptor, request, (RawTableView) request.table());
    }

    private void mockBrokenDescriptor() throws Exception {
        when(project.hasArtefact(ProjectDescriptor.FILE_NAME)).thenReturn(true);
        var descriptorResource = mock(AProjectResource.class);
        when(descriptorResource.getContent()).thenReturn(new ByteArrayInputStream("<broken".getBytes()));
        when(projectFilesService.getResource(root, ProjectDescriptor.FILE_NAME, null)).thenReturn(descriptorResource);
    }

    /** The creator writing tables for real, as the endpoint does. */
    private TableCreatorService markdownCreator() {
        var formatting = mock(TableFormatting.class);
        return new TableCreatorService(new TableWritersFactory(formatting), new TableWriterExecutor(),
                projectFilesService, projectFileRootFactory, systemPropertiesService, formatting, markdownTableFiles);
    }

    /** A compiled module written as a folder of Markdown files, holding one table. */
    private ProjectModel markdownModule() throws Exception {
        Files.writeString(dir.resolve(ProjectDescriptor.FILE_NAME), """
                <project>
                    <name>Greetings</name>
                    <modules>
                        <module>
                            <name>Greetings</name>
                            <rules-root path="rules/Greetings"/>
                        </module>
                    </modules>
                </project>
                """);
        var folder = Files.createDirectories(dir.resolve("rules/Greetings/rates"));
        Files.writeString(folder.resolveSibling("greeting.md"), """
                ---
                table: SmartRules String greeting(Integer hour)
                ---

                | Hour  | Greeting       |
                |-------|----------------|
                | 0-11  | Good Morning   |
                | 12-23 | Good Afternoon |
                """);
        Files.writeString(folder.resolve("discount.md"), """
                ---
                table: SmartRules Double discount(Integer age)
                ---

                | Age    | Discount |
                |--------|----------|
                | 0-120  | 0.1      |
                """);
        return TableTestProjects.projectModel(dir);
    }

    /** Writes the created file into the project, returning its text. */
    private String written(String path) throws IOException {
        var text = new String(createdResources.get(path), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve(path), text);
        return text;
    }

    /** The table of the project as a fresh compilation reads it. */
    private IOpenLTable compiled(String name) {
        return TableTestProjects.table(TableTestProjects.projectModel(dir), name);
    }

    private static RawTableView premium() {
        return RawTableView.builder()
                .kind(TableKind.RULES)
                .name("Premium")
                .source(List.of(
                        List.of(cell("SmartRules String Premium(Integer age)", 2), RawTableCell.COVERED_CELL),
                        List.of(cell("Age"), cell("Premium")),
                        List.of(cell("0-17"), cell("Low")),
                        List.of(cell("18-120"), cell("High"))))
                .build();
    }

    private static CreateNewTableRequest request(String modulePath, RawTableView table) {
        return new CreateNewTableRequest("Greeting", "Greeting", modulePath, table, null);
    }

    private static ProjectDescriptor simpleDescriptor() {
        var module = new Module();
        module.setName("Main");
        module.setRulesRootPath("Main.xlsx");
        var descriptor = new ProjectDescriptor();
        descriptor.setName("Example");
        descriptor.setModules(List.of(module));
        return descriptor;
    }

    /** A descriptor whose only declaration is a wildcard matching the module the tests create. */
    private static ProjectDescriptor wildcardDescriptor() {
        var module = new Module();
        module.setRulesRootPath("rules/*.xlsx");
        var descriptor = new ProjectDescriptor();
        descriptor.setName("Example");
        descriptor.setModules(List.of(module));
        return descriptor;
    }

    private static RawTableView rawTable(List<List<RawTableCell>> source) {
        return RawTableView.builder()
                .kind(TableKind.RULES)
                .name("Greeting")
                .source(source)
                .build();
    }

    private static List<List<RawTableCell>> mergedHeader() {
        return List.of(
                List.of(cell("Rules Boolean Greeting()", 2), RawTableCell.COVERED_CELL),
                List.of(cell("Condition"), cell("Result")),
                List.of(cell("true"), cell("true")));
    }

    private static RawTableCell cell(Object value) {
        return RawTableCell.builder().value(value).build();
    }

    private static RawTableCell cell(Object value, int colspan) {
        return RawTableCell.builder().value(value).colspan(colspan).build();
    }
}
