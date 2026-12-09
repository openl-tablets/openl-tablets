package org.openl.rules.excel.builder.export;

import static org.openl.rules.excel.builder.export.DefaultValueCellWriter.writeDefaultValueToCell;
import static org.openl.rules.excel.builder.template.ExcelTemplateUtils.DATA_TABLE_NAME;
import static org.openl.rules.excel.builder.template.ExcelTemplateUtils.DATA_TABLE_TYPE;

import java.util.Arrays;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;

import org.openl.rules.excel.builder.CellRangeSettings;
import org.openl.rules.excel.builder.template.DataTableStyleImpl;
import org.openl.rules.excel.builder.template.TableStyle;
import org.openl.rules.model.scaffolding.FieldModel;
import org.openl.rules.model.scaffolding.data.DataModel;
import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.util.CollectionUtils;

@Slf4j
public class DataTableExporter extends AbstractOpenlTableExporter<DataModel> {

    public static final String DATA_SHEET = "Data Table";
    public static final int ROWS_COUNT = 3;
    public static final String KEYWORD = "this";


    @Override
    protected Cursor exportTable(DataModel model, Cursor startPosition, TableStyle defaultStyle, Sheet sheet) {
        log.debug("exporting data table with name {}", model.getName());
        var style = (DataTableStyleImpl) defaultStyle;

        var dataTableHeaderTemplate = style.getHeaderTemplate();
        var headerSettings = style.getHeaderSizeSettings();

        var subheaderStyle = style.getSubheaderStyle();

        var tableNameFont = style.getTableNameFont();
        var typeFont = style.getTypeFont();

        var headerStyle = style.getHeaderStyle();
        var dateStyle = style.getDateStyle();
        var dateTimeStyle = style.getDateTimeStyle();

        var type = model.getType();
        var dataHeaderText = dataTableHeaderTemplate.getString().replace(DATA_TABLE_TYPE, type);
        dataHeaderText = dataHeaderText.replace(DATA_TABLE_NAME, model.getName());

        List<FieldModel> fields = model.getDatatypeModel().getFields();
        int width = CollectionUtils.isEmpty(fields) ? 0 : fields.size() - 1;
        addMergedHeader(sheet, startPosition, headerStyle, new CellRangeSettings(headerSettings.getHeight(), width));

        Cell topLeftCell = PoiExcelHelper.getOrCreateCell(startPosition.getColumn(), startPosition.getRow(), sheet);
        var dtHeader = new XSSFRichTextString(dataHeaderText);
        var typeStart = dataHeaderText.indexOf(type);
        var typeEnd = typeStart + type.length();
        dtHeader.applyFont(typeStart, typeEnd, typeFont);
        dtHeader.applyFont(typeEnd + 1, dataHeaderText.length() - 1, tableNameFont);
        topLeftCell.setCellValue(dtHeader);
        startPosition = startPosition.moveDown(headerSettings.getHeight());

        var endPosition = startPosition;

        if (CollectionUtils.isNotEmpty(fields)) {
            for (FieldModel fm : fields) {
                var fieldName = fm.getName();
                String formattedName;
                if (fieldName.equals(KEYWORD)) {
                    formattedName = "result";
                } else {
                    formattedName = formatName(fieldName);

                }

                var next = endPosition.moveDown(1);
                Cell subheaderCell = PoiExcelHelper.getOrCreateCell(next.getColumn(), next.getRow(), sheet);
                subheaderCell.setCellValue(fieldName);
                subheaderCell.setCellStyle(subheaderStyle);

                next = next.moveDown(1);
                Cell columnHeaderCell = PoiExcelHelper.getOrCreateCell(next.getColumn(), next.getRow(), sheet);
                columnHeaderCell.setCellValue(formattedName);
                columnHeaderCell.setCellStyle(style.getColumnHeaderStyle());

                next = next.moveDown(1);
                Cell rowCell = PoiExcelHelper.getOrCreateCell(next.getColumn(), next.getRow(), sheet);
                writeDefaultValueToCell(model, fm, rowCell, dateStyle, dateTimeStyle);
                var styleAfterWrite = rowCell.getCellStyle();
                if (styleAfterWrite.getDataFormat() == 0) {
                    rowCell.setCellStyle(style.getRowStyle().getValueStyle());
                }

                endPosition = next.moveUp(ROWS_COUNT).moveRight(1);
            }
        }
        if (width > 0) {
            endPosition = endPosition.moveDown(ROWS_COUNT).moveLeft(width + 1);
        } else {
            endPosition = endPosition.moveDown(ROWS_COUNT).setColumn(1);
        }
        return new Cursor(endPosition.getColumn(), endPosition.getRow());
    }

    private String formatName(String fieldName) {
        return StringUtils.join(Arrays.stream(StringUtils.splitByCharacterTypeCamelCase(fieldName))
                .map(StringUtils::capitalize)
                .toList(), ' ');
    }

}
