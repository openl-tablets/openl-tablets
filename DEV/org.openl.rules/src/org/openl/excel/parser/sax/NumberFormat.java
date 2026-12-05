package org.openl.excel.parser.sax;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class NumberFormat {
    private final int formatIndex;
    private final String formatString;
}
