package org.openl.rules.excel.builder.template.row;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.CellStyle;

@Getter
@RequiredArgsConstructor
public class NameValueRowStyleImpl implements NameValueRowStyle {

    private final CellStyle nameStyle;
    private final CellStyle valueStyle;
}
