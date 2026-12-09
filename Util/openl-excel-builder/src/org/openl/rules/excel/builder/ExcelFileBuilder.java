package org.openl.rules.excel.builder;

import static org.openl.rules.excel.builder.export.DataTableExporter.DATA_SHEET;
import static org.openl.rules.excel.builder.export.DatatypeTableExporter.DATATYPES_SHEET;
import static org.openl.rules.excel.builder.export.EnvironmentTableExporter.ENV_SHEET;
import static org.openl.rules.excel.builder.export.SpreadsheetResultTableExporter.SPR_RESULT_SHEET;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import org.openl.rules.excel.builder.export.DataTableExporter;
import org.openl.rules.excel.builder.export.DatatypeTableExporter;
import org.openl.rules.excel.builder.export.EnvironmentTableExporter;
import org.openl.rules.excel.builder.export.SpreadsheetResultTableExporter;
import org.openl.rules.excel.builder.export.VocabularyTableExporter;
import org.openl.rules.excel.builder.template.ExcelTemplateUtils;
import org.openl.rules.excel.builder.template.SpreadsheetTableStyleImpl;
import org.openl.rules.excel.builder.template.TableStyle;
import org.openl.rules.model.scaffolding.ProjectModel;
import org.openl.rules.model.scaffolding.SpreadsheetModel;
import org.openl.rules.model.scaffolding.StepModel;
import org.openl.rules.model.scaffolding.data.DataModel;
import org.openl.rules.model.scaffolding.environment.EnvironmentModel;
import org.openl.util.CollectionUtils;

/**
 * Build the xlsx datatype spreadsheet from the given data type list
 */
public final class ExcelFileBuilder {


    private ExcelFileBuilder() {
    }

    /**
     * Generate the vocabularies and the data types of the project to the output stream.
     *
     * @param projectModel - model of the project.
     * @param outputStream - output stream with models.
     * @throws IOException when the workbook cannot be written to the stream
     */
    public static void generateDataTypes(ProjectModel projectModel, OutputStream outputStream) throws IOException {
        writeDataTypes(projectModel, outputStream);
    }

    /**
     * Generate spreadsheets with environment.
     *
     * @param outputStream      - output stream with models.
     * @throws IOException when the workbook cannot be written to the stream
     */
    public static void generateAlgorithmsModule(List<SpreadsheetModel> spreadsheetModels,
                                                List<DataModel> dataModels,
                                                OutputStream outputStream,
                                                EnvironmentModel model) throws IOException {
        writeAlgorithmsModule(spreadsheetModels, dataModels, outputStream, model);
    }

    /**
     * Writing models to Excel file with styles from template.
     */
    private static void writeDataTypes(ProjectModel projectModel, OutputStream outputStream) throws IOException {
        try (SXSSFWorkbook workbook = ExcelTemplateUtils.getTemplate()) {
            Map<String, TableStyle> stylesMap = ExcelTemplateUtils.extractTemplateInfo(workbook);
            writeDataTypes(projectModel, workbook, stylesMap.get(DATATYPES_SHEET));
            autoSizeSheets(workbook);
            workbook.write(outputStream);
        }
    }

    /** The vocabularies go first, and the data types that refer to them below. */
    private static void writeDataTypes(ProjectModel projectModel, SXSSFWorkbook workbook, TableStyle tableStyle) {
        var dtSheet = createSheet(workbook, DATATYPES_SHEET);
        var vocabularyTableExporter = new VocabularyTableExporter();
        vocabularyTableExporter.setTableStyle(tableStyle);
        vocabularyTableExporter.export(projectModel.getVocabularyModels(), dtSheet);
        var datatypeTableExporter = new DatatypeTableExporter();
        datatypeTableExporter.setTableStyle(tableStyle);
        datatypeTableExporter.export(projectModel.getDatatypeModels(), dtSheet);
        dtSheet.validateMergedRegions();
    }

    private static void writeSpreadsheets(List<SpreadsheetModel> spreadsheetModels,
                                          SXSSFWorkbook workbook,
                                          TableStyle tableStyle) {
        var sprSheet = createSheet(workbook, SPR_RESULT_SHEET);
        var sprTableExporter = new SpreadsheetResultTableExporter();
        var reservedWords = spreadsheetModels.stream()
                .map(SpreadsheetModel::getSteps)
                .flatMap(Collection::stream)
                .map(StepModel::getName)
                .collect(Collectors.toSet());
        editTextIfNeeded((SpreadsheetTableStyleImpl) tableStyle, reservedWords);
        sprTableExporter.setTableStyle(tableStyle);
        sprTableExporter.export(spreadsheetModels, sprSheet);
        sprSheet.validateMergedRegions();
    }

    private static void editTextIfNeeded(SpreadsheetTableStyleImpl tableStyle, Set<String> reservedWords) {
        var defaultValueHeader = tableStyle.getValueHeaderText();
        if (defaultValueHeader == null) {
            return;
        }
        String valueHeaderText = makeName(defaultValueHeader, reservedWords);
        if (!defaultValueHeader.equals(valueHeaderText)) {
            tableStyle.setValueHeaderText(valueHeaderText);
        }
    }

    private static String makeName(String text, Set<String> reservedWords) {
        if (CollectionUtils.isNotEmpty(reservedWords) && reservedWords.contains(text)) {
            text += "1";
            return makeName(text, reservedWords);
        }
        return text;
    }

    private static void writeDataTables(List<DataModel> dataModels, SXSSFWorkbook workbook, TableStyle tableStyle) {
        var dataTableSheet = createSheet(workbook, DATA_SHEET);
        var dtExporter = new DataTableExporter();
        dtExporter.setTableStyle(tableStyle);
        dtExporter.export(dataModels, dataTableSheet);
        dataTableSheet.validateMergedRegions();
    }

    private static void writeAlgorithmsModule(List<SpreadsheetModel> spreadsheetModels,
                                              List<DataModel> dataModels,
                                              OutputStream outputStream,
                                              EnvironmentModel environmentModel) throws IOException {
        try (SXSSFWorkbook workbook = ExcelTemplateUtils.getTemplate()) {
            Map<String, TableStyle> stylesMap = ExcelTemplateUtils.extractTemplateInfo(workbook);
            var sprStyle = stylesMap.get(SPR_RESULT_SHEET);
            var envStyle = stylesMap.get(ENV_SHEET);
            var dataTableStyle = stylesMap.get(DATA_SHEET);
            writeSpreadsheets(spreadsheetModels, workbook, sprStyle);
            writeEnvironment(environmentModel, workbook, envStyle);
            writeDataTables(dataModels, workbook, dataTableStyle);
            autoSizeSheets(workbook);
            workbook.write(outputStream);
        }
    }

    private static void writeEnvironment(EnvironmentModel environmentModel, SXSSFWorkbook workbook, TableStyle style) {
        if (environmentModel == null) {
            return;
        }
        var envSheet = createSheet(workbook, ENV_SHEET);
        var environmentTableExporter = new EnvironmentTableExporter();
        environmentTableExporter.setTableStyle(style);
        environmentTableExporter.export(List.of(environmentModel), envSheet);
        envSheet.validateMergedRegions();
    }

    /**
     * Creates a sheet whose columns are measured as its rows are written, before they leave the memory.
     */
    private static SXSSFSheet createSheet(SXSSFWorkbook workbook, String name) {
        var sheet = workbook.createSheet(name);
        sheet.trackAllColumnsForAutoSizing();
        return sheet;
    }

    /**
     * Make sheets readable: every column fits the widest text of the whole sheet.
     *
     * @param workbook - target document.
     */
    private static void autoSizeSheets(SXSSFWorkbook workbook) {
        var numberOfSheets = workbook.getNumberOfSheets();
        for (var i = 0; i < numberOfSheets; i++) {
            autoSizeColumns(workbook.getSheetAt(i));
        }
    }

    /**
     * Sizes every column that holds a cell: the columns of the rows already written to the disk, and the ones of the
     * rows still in the memory.
     */
    private static void autoSizeColumns(SXSSFSheet sheet) {
        var columns = new TreeSet<>(sheet.getTrackedColumnsForAutoSizing());
        for (var row : sheet) {
            for (var cell : row) {
                columns.add(cell.getColumnIndex());
            }
        }
        for (var column : columns) {
            sheet.autoSizeColumn(column, true);
        }
    }

}
