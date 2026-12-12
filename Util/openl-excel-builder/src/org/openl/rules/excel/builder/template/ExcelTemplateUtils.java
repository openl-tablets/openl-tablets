package org.openl.rules.excel.builder.template;

import static org.openl.rules.excel.builder.export.DataTableExporter.DATA_SHEET;
import static org.openl.rules.excel.builder.export.DatatypeTableExporter.DATATYPES_SHEET;
import static org.openl.rules.excel.builder.export.EnvironmentTableExporter.ENV_SHEET;
import static org.openl.rules.excel.builder.export.SpreadsheetResultTableExporter.SPR_RESULT_SHEET;

import java.io.IOException;
import java.util.Map;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.openl.rules.excel.builder.CellRangeSettings;
import org.openl.rules.excel.builder.template.row.DataTypeTableRowStyleImpl;
import org.openl.rules.excel.builder.template.row.NameValueRowStyle;
import org.openl.rules.excel.builder.template.row.NameValueRowStyleImpl;
import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.rules.table.xls.formatters.FormatConstants;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ExcelTemplateUtils {

    public static final byte LEFT_MARGIN = 1;
    public static final byte TOP_MARGIN = 2;
    public static final String DATATYPE_DEFINITION = "{datatype.name}";
    public static final String DATA_TABLE_NAME = "{table.name}";
    public static final String DATA_TABLE_TYPE = "{returnType}";
    public static final short DATE_TIME_FORMAT = (short) BuiltinFormats.getBuiltinFormat("m/d/yy h:mm");
    public static final short DATE_FORMAT = (short) BuiltinFormats
            .getBuiltinFormat(FormatConstants.DEFAULT_XLS_DATE_FORMAT);
    private static final String TEMPLATE = "template.xlsx";

    /**
     * Opens an empty workbook that holds the cell styles and the fonts of the template.
     *
     * @throws IOException when the template cannot be read
     */
    public static SXSSFWorkbook getTemplate() throws IOException {
        var template = readTemplate();
        var sheets = template.getNumberOfSheets();
        for (var i = 0; i < sheets; i++) {
            template.removeSheetAt(0);
        }
        return new SXSSFWorkbook(template);
    }

    /**
     * Reads the styles of the tables of the template into the target workbook, by the name of the sheet a table goes to.
     *
     * @throws IOException when the template cannot be read
     */
    public static Map<String, TableStyle> extractTemplateInfo(Workbook targetWorkbook) throws IOException {
        try (var wb = readTemplate()) {
            return Map.of(DATATYPES_SHEET,
                    extractDatatypeStyle(wb.getSheet(DATATYPES_SHEET), targetWorkbook),
                    SPR_RESULT_SHEET,
                    extractSpreadSheetResultStyle(wb.getSheet(SPR_RESULT_SHEET), targetWorkbook),
                    ENV_SHEET,
                    extractEnvStyle(wb.getSheet(ENV_SHEET), targetWorkbook),
                    DATA_SHEET,
                    extractDataTableStyle(wb.getSheet(DATA_SHEET), targetWorkbook));
        }
    }

    private static XSSFWorkbook readTemplate() throws IOException {
        try (var stream = ExcelTemplateUtils.class.getClassLoader().getResourceAsStream(TEMPLATE)) {
            if (stream == null) {
                throw new IOException("The template '%s' is not found.".formatted(TEMPLATE));
            }
            // The workbook reads the whole stream and leaves it open.
            return new XSSFWorkbook(stream);
        }
    }

    private static TableStyle extractSpreadSheetResultStyle(Sheet sprResultSheet, Workbook targetWorkbook) {
        Cell sprResultHeader = extractTableHeader(sprResultSheet);
        CellStyle targetTableHeaderStyle = copyCellStyle(targetWorkbook, sprResultHeader);

        var sprTableHeaderText = sprResultHeader.getRichStringCellValue();

        var headerRegion = sprResultSheet.getMergedRegion(0);
        var headerSettings = new CellRangeSettings(headerRegion);

        var sprColumnHeaders = sprResultSheet.getRow(TOP_MARGIN + 1);
        var sprStepHeader = sprColumnHeaders.getCell(LEFT_MARGIN);
        var sprValueHeader = sprColumnHeaders.getCell(LEFT_MARGIN + 1);

        var headerRowStyle = extractRowStyle(targetWorkbook, sprColumnHeaders);

        var stepHeader = sprStepHeader.getStringCellValue();
        var valueHeader = sprValueHeader.getStringCellValue();

        var rowStyle = extractRowStyle(targetWorkbook, sprResultSheet.getRow(TOP_MARGIN + 2));
        var lastRowStyle = extractRowStyle(targetWorkbook, sprResultSheet.getRow(TOP_MARGIN + 3));

        return new SpreadsheetTableStyleImpl(sprTableHeaderText,
                targetTableHeaderStyle,
                headerSettings,
                headerRowStyle,
                stepHeader,
                valueHeader,
                rowStyle,
                lastRowStyle);
    }

    private static TableStyle extractDatatypeStyle(Sheet dataTypeSheet, Workbook targetWorkbook) {
        Cell datatypeHeaderCell = extractTableHeader(dataTypeSheet);

        var headerRegion = dataTypeSheet.getMergedRegion(0);
        var headerSettings = new CellRangeSettings(headerRegion);

        CellStyle targetHeaderStyle = copyCellStyle(targetWorkbook, datatypeHeaderCell);

        var headerValueString = datatypeHeaderCell.getRichStringCellValue();
        var headerText = headerValueString.getString();
        var start = headerText.indexOf(DATATYPE_DEFINITION);
        var datatypeFont = ((XSSFRichTextString) headerValueString).getFontAtIndex(start);

        Font targetFont = copyFont(targetWorkbook, datatypeFont);

        var datatypeFieldRow = dataTypeSheet.getRow(TOP_MARGIN + 1);

        var dtFieldClass = datatypeFieldRow.getCell(LEFT_MARGIN);
        CellStyle targetClassStyle = copyCellStyle(targetWorkbook, dtFieldClass);

        var dtFieldName = datatypeFieldRow.getCell(LEFT_MARGIN + 1);
        CellStyle targetNameStyle = copyCellStyle(targetWorkbook, dtFieldName);

        var datatypeDefaultValueCell = datatypeFieldRow.getCell(LEFT_MARGIN + 2);
        var dvStyle = datatypeDefaultValueCell.getCellStyle();
        CellStyle targetDefaultValueStyle = copyStyle(targetWorkbook, dvStyle);
        CellStyle dateStyle = copyStyle(targetWorkbook, dvStyle);
        dateStyle.setDataFormat(DATE_FORMAT);

        CellStyle dateTimeStyle = copyStyle(targetWorkbook, dvStyle);
        dateTimeStyle.setDataFormat(DATE_TIME_FORMAT);

        var rowStyle = new DataTypeTableRowStyleImpl(targetClassStyle,
                targetNameStyle,
                targetDefaultValueStyle);

        var lastDataTypeRow = dataTypeSheet.getRow(TOP_MARGIN + 2);

        var dtLastFieldClassStyle = lastDataTypeRow.getCell(LEFT_MARGIN);
        CellStyle targetLastClassStyle = copyCellStyle(targetWorkbook, dtLastFieldClassStyle);

        var dtLastFieldNameStyle = lastDataTypeRow.getCell(LEFT_MARGIN + 1);
        CellStyle targetLastFieldNameStyle = copyCellStyle(targetWorkbook, dtLastFieldNameStyle);

        var dtLastDefaultValueCell = lastDataTypeRow.getCell(LEFT_MARGIN + 2);
        CellStyle targetLastDefaultValueStyle = copyCellStyle(targetWorkbook, dtLastDefaultValueCell);
        var lastRowStyle = new DataTypeTableRowStyleImpl(targetLastClassStyle,
                targetLastFieldNameStyle,
                targetLastDefaultValueStyle);

        return new DataTypeTableStyleImpl(headerValueString,
                targetHeaderStyle,
                headerSettings,
                rowStyle,
                dateStyle,
                dateTimeStyle,
                lastRowStyle,
                targetFont);

    }

    private static Font copyFont(Workbook targetWorkbook, Font sourceFont) {
        var targetFont = targetWorkbook.createFont();
        targetFont.setBold(sourceFont.getBold());
        targetFont.setFontHeight(sourceFont.getFontHeight());
        targetFont.setColor(sourceFont.getColor());
        targetFont.setFontName(sourceFont.getFontName());
        targetFont.setItalic(sourceFont.getItalic());
        return targetFont;
    }

    private static TableStyle extractEnvStyle(Sheet envSheet, Workbook targetWorkbook) {
        Cell envHeaderCell = extractTableHeader(envSheet);
        CellStyle targetTableHeaderStyle = copyCellStyle(targetWorkbook, envHeaderCell);

        var envHeaderText = envHeaderCell.getRichStringCellValue();

        var headerRegion = envSheet.getMergedRegion(0);
        var headerSettings = new CellRangeSettings(headerRegion);

        var regularRow = envSheet.getRow(TOP_MARGIN + 1);

        NameValueRowStyle regularRowStyle = extractRowStyle(targetWorkbook, regularRow);

        var lastRow = envSheet.getRow(TOP_MARGIN + 2);

        NameValueRowStyle lastRowStyle = extractRowStyle(targetWorkbook, lastRow);

        return new EnvironmentTableStyleImpl(envHeaderText,
                targetTableHeaderStyle,
                headerSettings,
                regularRowStyle,
                lastRowStyle);
    }

    private static TableStyle extractDataTableStyle(Sheet dataSheet, Workbook targetWorkbook) {
        Cell dataTableHeader = extractTableHeader(dataSheet);
        CellStyle targetHeaderStyle = copyCellStyle(targetWorkbook, dataTableHeader);

        var headerRegion = dataSheet.getMergedRegion(0);
        var headerSettings = new CellRangeSettings(headerRegion);

        var headerText = (XSSFRichTextString) dataTableHeader.getRichStringCellValue();
        var headerTextString = headerText.getString();
        var sourceTypeFont = headerText.getFontAtIndex(headerTextString.indexOf(DATA_TABLE_TYPE));
        var sourceTableNameFont = headerText.getFontAtIndex(headerTextString.indexOf(DATA_TABLE_NAME));

        Font typeFont = copyFont(targetWorkbook, sourceTypeFont);
        Font tableNameFont = copyFont(targetWorkbook, sourceTableNameFont);

        var subheaderRow = dataSheet.getRow(TOP_MARGIN + 1);
        var subheaderCell = subheaderRow.getCell(LEFT_MARGIN);
        CellStyle targetSubheaderStyle = copyCellStyle(targetWorkbook, subheaderCell);

        var columnHeaderRow = dataSheet.getRow(TOP_MARGIN + 2);
        var columnHeaderCell = columnHeaderRow.getCell(LEFT_MARGIN);
        CellStyle columnHeaderStyle = copyCellStyle(targetWorkbook, columnHeaderCell);

        var valueRow = dataSheet.getRow(TOP_MARGIN + 3);
        var valueCell = valueRow.getCell(LEFT_MARGIN);
        CellStyle valueCellStyle = copyCellStyle(targetWorkbook, valueCell);

        CellStyle dateFieldStyle = copyStyle(targetWorkbook, valueCellStyle);
        dateFieldStyle.setDataFormat(DATE_FORMAT);
        CellStyle dateTimeFieldStyle = copyStyle(targetWorkbook, valueCellStyle);
        dateTimeFieldStyle.setDataFormat(DATE_TIME_FORMAT);

        return new DataTableStyleImpl(headerText,
                targetHeaderStyle,
                headerSettings,
                typeFont,
                tableNameFont,
                targetSubheaderStyle,
                columnHeaderStyle,
                new NameValueRowStyleImpl(valueCellStyle, valueCellStyle),
                dateFieldStyle,
                dateTimeFieldStyle);
    }

    private static NameValueRowStyle extractRowStyle(Workbook targetWorkbook, Row regularRow) {
        var regularNameCell = regularRow.getCell(LEFT_MARGIN);
        CellStyle targetNameStyle = copyCellStyle(targetWorkbook, regularNameCell);

        var regularValueCell = regularRow.getCell(LEFT_MARGIN + 1);
        CellStyle targetValueStyle = copyCellStyle(targetWorkbook, regularValueCell);

        return new NameValueRowStyleImpl(targetNameStyle, targetValueStyle);
    }

    private static CellStyle copyCellStyle(Workbook targetWorkbook, Cell sourceCell) {
        var classStyle = sourceCell.getCellStyle();
        return copyStyle(targetWorkbook, classStyle);
    }

    private static Cell extractTableHeader(Sheet dataTypeSheet) {
        var datatypeHeaderRow = dataTypeSheet.getRow(TOP_MARGIN);
        return datatypeHeaderRow.getCell(LEFT_MARGIN);
    }

    private static CellStyle copyStyle(Workbook targetWorkbook, CellStyle style) {
        return PoiExcelHelper.copyStyle(style, targetWorkbook);
    }
}
