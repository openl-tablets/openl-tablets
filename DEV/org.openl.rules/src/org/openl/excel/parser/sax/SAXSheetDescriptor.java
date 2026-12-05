package org.openl.excel.parser.sax;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.excel.parser.SheetDescriptor;

@Setter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public final class SAXSheetDescriptor implements SheetDescriptor {
    private final String name;
    private final int index;
    private final String relationId;

    private int firstRowNum;
    private int firstColNum;
}
