package org.openl.rules.excel.builder.template;

import lombok.Getter;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.RichTextString;

import org.openl.rules.excel.builder.CellRangeSettings;
import org.openl.rules.excel.builder.template.row.DataTypeRowStyle;

@Getter
public class DataTypeTableStyleImpl extends DefaultTableStyleImpl {

    private final DataTypeRowStyle rowStyle;
    private final CellStyle dateStyle;
    private final CellStyle dateTimeStyle;
    private final DataTypeRowStyle lastRowStyle;
    private final Font headerFont;

    // The style keeps every cell style and font of the table template.
    @SuppressWarnings("java:S107")
    public DataTypeTableStyleImpl(RichTextString headerTextTemplate,
                                  CellStyle headerStyle,
                                  CellRangeSettings headerSizeSettings,
                                  DataTypeRowStyle rowStyle,
                                  CellStyle dateFieldStyle,
                                  CellStyle dateTimeFieldStyle,
                                  DataTypeRowStyle lastRowStyle,
                                  Font datatypeFont) {
        super(headerTextTemplate, headerStyle, headerSizeSettings);
        this.rowStyle = rowStyle;
        this.dateStyle = dateFieldStyle;
        this.lastRowStyle = lastRowStyle;
        this.headerFont = datatypeFont;
        this.dateTimeStyle = dateTimeFieldStyle;
    }
}
