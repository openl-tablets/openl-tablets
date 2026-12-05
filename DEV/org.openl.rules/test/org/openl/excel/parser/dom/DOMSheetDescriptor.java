package org.openl.excel.parser.dom;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.excel.parser.SheetDescriptor;

@Setter
@Getter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class DOMSheetDescriptor implements SheetDescriptor {
    private final String name;
    private final int index;

    private int firstRowNum;
    private int firstColNum;
}
