package org.openl.excel.parser.event;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.excel.parser.SheetDescriptor;

@Setter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public class EventSheetDescriptor implements SheetDescriptor {
    private final String name;
    private final int index;
    private final int offset;

    private int firstRowNum;
    private int firstColNum;
}
