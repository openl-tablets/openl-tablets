package org.openl.rules.excel.builder.template;

import lombok.Getter;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.RichTextString;

import org.openl.rules.excel.builder.CellRangeSettings;
import org.openl.rules.excel.builder.template.row.NameValueRowStyle;

@Getter
public class DataTableStyleImpl extends DefaultTableStyleImpl {

    private final Font typeFont;
    private final Font tableNameFont;
    private final CellStyle subheaderStyle;
    private final CellStyle columnHeaderStyle;
    private final NameValueRowStyle rowStyle;
    private final CellStyle dateStyle;
    private final CellStyle dateTimeStyle;

    // The style keeps every cell style and font of the table template.
    @SuppressWarnings("java:S107")
    public DataTableStyleImpl(RichTextString headerTextTemplate,
                              CellStyle headerStyle,
                              CellRangeSettings headerSizeSettings,
                              Font typeFont,
                              Font tableNameFont,
                              CellStyle subheaderStyle,
                              CellStyle columnHeaderStyle,
                              NameValueRowStyle rowStyle,
                              CellStyle dateFieldStyle,
                              CellStyle dateTimeFieldStyle) {
        super(headerTextTemplate, headerStyle, headerSizeSettings);
        this.typeFont = typeFont;
        this.tableNameFont = tableNameFont;
        this.subheaderStyle = subheaderStyle;
        this.columnHeaderStyle = columnHeaderStyle;
        this.rowStyle = rowStyle;
        this.dateStyle = dateFieldStyle;
        this.dateTimeStyle = dateTimeFieldStyle;
    }
}
