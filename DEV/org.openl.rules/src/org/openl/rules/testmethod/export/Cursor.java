package org.openl.rules.testmethod.export;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class Cursor {
    private final int rowNum;
    private final int colNum;
}
