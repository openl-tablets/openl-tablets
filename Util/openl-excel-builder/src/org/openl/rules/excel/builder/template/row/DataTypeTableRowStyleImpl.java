package org.openl.rules.excel.builder.template.row;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.CellStyle;

@Getter
@RequiredArgsConstructor
public class DataTypeTableRowStyleImpl implements DataTypeRowStyle {

    private final CellStyle typeStyle;
    private final CellStyle nameStyle;
    private final CellStyle valueStyle;
}
