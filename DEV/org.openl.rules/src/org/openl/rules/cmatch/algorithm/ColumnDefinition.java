package org.openl.rules.cmatch.algorithm;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public class ColumnDefinition {
    private final String name;
    private final boolean isMultipleValueAllowed;
}
